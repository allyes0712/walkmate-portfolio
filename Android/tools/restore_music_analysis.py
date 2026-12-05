"""Merge matching legacy analysis into a NEW copy of the current music DB.

Usage: python3 tools/restore_music_analysis.py CURRENT_DB LEGACY_DB NEW_OUTPUT_DB
Requires stopped-app DB/WAL snapshots. Does not deploy or alter either source.
Mirrors TrackAnalysisAggregator's score and BPM rules; keeps song/playback metadata.
"""
import collections
import json
import sqlite3
import sys
from pathlib import Path
from rebuild_music_from_history import normalize


def identity(track):
    duration = track['durationMs']
    if not duration or duration <= 0 or not normalize(track['title']) or not normalize(track['artist']):
        return None
    return normalize(track['title']), normalize(track['artist']), (duration + 500) // 1000


def aggregate_bpm(rows):
    average, count, pending, previous, status = None, 0, None, None, 'EMPTY'
    decisions = {r['id']: 'ACCEPTED' for r in rows}
    def similar(value, reference):
        return abs(value-reference) <= max(6, reference * .08)
    def pending_status(value, reference):
        ratio = value / max(reference, 1)
        return 'HALF_DOUBLE_PENDING' if .45 <= ratio <= .55 or 1.9 <= ratio <= 2.1 else 'OUTLIER_PENDING'
    for row in rows:
        value = row['bpm']
        if average is None:
            average, count, status = value, 1, 'STABLE'
        elif pending is not None:
            if similar(value, average):
                decisions[pending['id']] = 'REJECTED_OUTLIER'
                decisions[row['id']] = 'ACCEPTED'
                average = (average * count + value) / (count + 1)
                count += 1
                pending, previous, status = None, None, 'OUTLIER_REJECTED'
            elif similar(value, pending['bpm']):
                previous = average
                decisions = {k: 'DISCARDED_BASELINE' if v in ('ACCEPTED', 'ACCEPTED_NEW_BASELINE') else v
                             for k, v in decisions.items()}
                decisions[pending['id']] = decisions[row['id']] = 'ACCEPTED_NEW_BASELINE'
                average, count, pending, status = (pending['bpm'] + value) / 2, 2, None, 'BASELINE_REPLACED'
            else:
                decisions[pending['id']] = 'REJECTED_OUTLIER'
                decisions[row['id']] = 'PENDING_OUTLIER'
                pending, status = row, pending_status(value, average)
        elif abs(value-average) >= 10 and abs(value-average) / max(average, 1) >= .2:
            decisions[row['id']] = 'PENDING_OUTLIER'
            pending, status = row, pending_status(value, average)
        else:
            decisions[row['id']] = 'ACCEPTED'
            average = (average * count + value) / (count + 1)
            count += 1
            previous, status = None, 'STABLE'
    return dict(tempoBpm=average, bpmAcceptedCount=count,
                bpmPendingOutlier=pending['bpm'] if pending else None,
                bpmPendingMeasurementId=pending['id'] if pending else None,
                bpmPreviousAverage=previous, bpmAggregateStatus=status), decisions


def rebuild_aggregates(db, track_id):
    runs = db.execute('SELECT * FROM media_analysis_runs WHERE trackId=? ORDER BY analyzedAtEpochMs,id', (track_id,)).fetchall()
    grouped = collections.defaultdict(list)
    for run in runs:
        scores = db.execute('SELECT * FROM media_analysis_scores WHERE analysisId=? ORDER BY score DESC,classIndex', (run['id'],)).fetchall()
        sound_count = 0
        for score in scores:
            if score['scoreType'] == 'SOUND':
                sound_count += 1
                if sound_count > 20:
                    continue
            grouped[(score['scoreType'], score['classIndex'])].append(score)
    db.execute('DELETE FROM media_aggregate_scores WHERE trackId=?', (track_id,))
    by_type = collections.defaultdict(list)
    for (kind, index), scores in grouped.items():
        total = sum(s['score'] for s in scores)
        by_type[kind].append((track_id, kind, index, scores[-1]['label'], total/len(runs),
                              total/len(scores), len(scores), len(runs)))
    for kind, rows in by_type.items():
        rows.sort(key=lambda r: (-r[4], r[2]))
        if kind == 'SOUND':
            rows = rows[:20]
        db.executemany('INSERT INTO media_aggregate_scores VALUES (?,?,?,?,?,?,?,?)', rows)
    measurements = db.execute('SELECT * FROM media_tempo_measurements WHERE trackId=? ORDER BY measuredAtEpochMs,id', (track_id,)).fetchall()
    fields, decisions = aggregate_bpm(measurements)
    fields['analysisCount'] = len(runs)
    if measurements:
        latest = measurements[-1]
        fields.update(tempoStatus='COMPLETED', tempoConfidence=latest['confidence'],
                      tempoAnalyzedSeconds=latest['analyzedSeconds'], tempoMessage=latest['message'])
    db.execute('UPDATE music_tracks SET '+','.join(k+'=?' for k in fields)+' WHERE id=?', (*fields.values(), track_id))
    db.executemany('UPDATE media_tempo_measurements SET decision=? WHERE id=?', [(v,k) for k,v in decisions.items()])


def restore(current, legacy, output):
    if Path(output).exists():
        raise ValueError('Output must be a new file')
    sources = [sqlite3.connect(Path(p).resolve().as_uri()+'?mode=ro', uri=True) for p in (current, legacy)]
    for source in sources:
        source.row_factory = sqlite3.Row
    db = sqlite3.connect(output)
    db.row_factory = sqlite3.Row
    try:
        sources[0].backup(db)
        db.execute('PRAGMA foreign_keys=ON')
        tracks = db.execute('SELECT * FROM music_tracks ORDER BY id').fetchall()
        playbacks = [tuple(r) for r in db.execute('SELECT * FROM media_playbacks ORDER BY id')]
        schema = [tuple(r) for r in db.execute('SELECT type,name,sql FROM sqlite_master ORDER BY name')]
        candidates = collections.defaultdict(list)
        for track in tracks:
            if identity(track): candidates[identity(track)].append(track['id'])
        restored = collections.Counter()
        affected = set()
        def insert(table, row, primary):
            existing = db.execute(f'SELECT * FROM {table} WHERE '+' AND '.join(k+'=?' for k in primary),
                                  tuple(row[k] for k in primary)).fetchone()
            if existing:
                # Decisions are recomputed, not source identity.
                if any(existing[k] != v for k,v in row.items() if k != 'decision'):
                    raise ValueError('Conflicting analysis ID; refusing duplicate overwrite')
                return
            db.execute(f'INSERT INTO {table} ({",".join(row)}) VALUES ({",".join("?" for _ in row)})', tuple(row.values()))
            restored[table] += 1
        with db:
            for old in sources[1].execute('SELECT * FROM music_tracks ORDER BY id'):
                matches = candidates.get(identity(old), [])
                if len(matches) != 1:
                    continue
                target = matches[0]
                runs = sources[1].execute('SELECT * FROM media_analysis_runs WHERE trackId=?', (old['id'],)).fetchall()
                measurements = sources[1].execute('SELECT * FROM media_tempo_measurements WHERE trackId=?', (old['id'],)).fetchall()
                if not runs and not measurements:
                    continue
                affected.add(target)
                for run in runs:
                    insert('media_analysis_runs', dict(run, trackId=target), ['id'])
                    for score in sources[1].execute('SELECT * FROM media_analysis_scores WHERE analysisId=?', (run['id'],)):
                        insert('media_analysis_scores', dict(score), ['analysisId','scoreType','classIndex'])
                for measurement in measurements:
                    insert('media_tempo_measurements', dict(measurement, trackId=target), ['id'])
            for track_id in affected:
                rebuild_aggregates(db, track_id)
            assert not db.execute('PRAGMA foreign_key_check').fetchall()
            assert db.execute('PRAGMA integrity_check').fetchone()[0] == 'ok'
            assert [tuple(r) for r in db.execute('SELECT * FROM media_playbacks ORDER BY id')] == playbacks
            assert [tuple(r) for r in db.execute('SELECT type,name,sql FROM sqlite_master ORDER BY name')] == schema
            analysis_fields = {'analysisCount', 'tempoStatus', 'tempoBpm', 'tempoConfidence', 'tempoAnalyzedSeconds',
                               'tempoMessage', 'bpmAcceptedCount', 'bpmPendingOutlier', 'bpmPendingMeasurementId',
                               'bpmPreviousAverage', 'bpmAggregateStatus'}
            after = db.execute('SELECT * FROM music_tracks ORDER BY id').fetchall()
            assert len(after) == len(tracks)
            assert all(all(a[k] == b[k] for k in a.keys() if k not in analysis_fields) for a,b in zip(tracks, after))
        db.execute('PRAGMA wal_checkpoint(TRUNCATE)')
        db.execute('PRAGMA journal_mode=DELETE')
        return dict(affectedSongs=len(affected), inserted=dict(restored), integrity='ok', songAndPlaybackMetadataPreserved=True)
    finally:
        db.close()
        for source in sources: source.close()


if __name__ == '__main__':
    print(json.dumps(restore(*sys.argv[1:]), indent=2))
