"""Build a NEW music DB from an offline, stopped-app backup; never modify the source.

Usage: python3 tools/rebuild_music_from_history.py SOURCE_DB HISTORY_PREFS OUTPUT_DB
The caller must back up DB + WAL before running this and stop the app before deployment.
Only the music tables in the output are reset. Room schema/identity are retained.
"""
import json
import sqlite3
import sys
import unicodedata
import uuid
import xml.etree.ElementTree as ET
from pathlib import Path


def normalize(value):
    value = unicodedata.normalize("NFKC", value).lower()
    return " ".join("".join(c if unicodedata.category(c)[0] in "LN" else " " for c in value).split())


def rebuild(source, prefs, output):
    source, prefs, output = map(Path, (source, prefs, output))
    if not source.is_file() or not prefs.is_file() or output.exists():
        raise ValueError("Source files must exist and output must be a new path")
    element = ET.parse(prefs).find("./string[@name='history_items_v1']")
    if element is None:
        raise ValueError("History source missing; refusing to reset")
    records = json.loads(element.text)
    if not isinstance(records, list) or not records:
        raise ValueError("Expected nonempty History list for this one-time rebuild")
    if len({r['id'] for r in records}) != len(records):
        raise ValueError("Duplicate History IDs")
    tracks, links = {}, {}
    entries = 0
    expected_count = 0
    for record in sorted(records, key=lambda r: r['timestamp']):
        playlist = record.get('playlist', [])
        if not playlist and record.get('mediaTitle'):
            raise ValueError("Legacy History has media but no playlist; review before rebuilding")
        for media in playlist:
            title, artist = media.get('title', ''), media.get('artist', '')
            duration = media.get('durationMs')
            if not normalize(title) or not normalize(artist) or not isinstance(duration, int) or duration <= 0:
                raise ValueError("Incomplete song identity; review before rebuilding")
            external = media.get('externalTrackId')
            key = (f"itunes:{external}" if external is not None and external >= 0 else
                   f"metadata:{normalize(artist)}|{normalize(title)}|{(duration + 500) // 1000}")
            end = record['timestamp']
            start = end - max(0, record.get('walkDurationSeconds', 0)) * 1000
            count = max(1, media.get('playCount', 1))
            entries += 1
            expected_count += count
            if key not in tracks:
                tracks[key] = dict(
                    id=str(uuid.uuid4()), canonicalKey=key, title=title, artist=artist,
                    sourcePackage='', sourceApp='', album='', artworkUrl='',
                    externalTrackId=external, collectionId=media.get('collectionId'),
                    durationMs=duration, trackViewUrl='', previewUrl='', genre='', releaseDate='',
                    startedAtEpochMs=start, lastStartedAtEpochMs=start, playbackCount=0,
                    endedAtEpochMs=end, endReason='WALK_FINISHED', tempoStatus=None,
                    tempoBpm=None, tempoConfidence=None, tempoAnalyzedSeconds=None, tempoMessage=None,
                    bpmAcceptedCount=0, bpmPendingOutlier=None, bpmPendingMeasurementId=None,
                    bpmPreviousAverage=None, bpmAggregateStatus='EMPTY', analysisCount=0)
            track = tracks[key]
            for field in ('title', 'artist', 'sourcePackage', 'album', 'artworkUrl', 'trackViewUrl',
                          'previewUrl', 'genre', 'releaseDate'):
                if media.get(field):
                    track[field] = media[field]
            if media.get('appName'):
                track['sourceApp'] = media['appName']
            track['startedAtEpochMs'] = min(start, track['startedAtEpochMs'])
            track['lastStartedAtEpochMs'] = max(start, track['lastStartedAtEpochMs'])
            track['endedAtEpochMs'] = max(end, track['endedAtEpochMs'])
            track['playbackCount'] += count
            link_id = f"walk:{record['id']}:{track['id']}"
            if link_id not in links:
                links[link_id] = dict(id=link_id, trackId=track['id'], historyId=record['id'],
                    contextType='WALK', observedPlayCount=0, playCount=0, startedAtEpochMs=start,
                    endedAtEpochMs=end, endReason='WALK_FINISHED',
                    sourcePackage=media.get('sourcePackage', ''), sourceApp=media.get('appName', ''))
            links[link_id]['observedPlayCount'] += count
            links[link_id]['playCount'] += count

    src = sqlite3.connect(f"{source.resolve().as_uri()}?mode=ro", uri=True)
    db = sqlite3.connect(output)
    try:
        src.backup(db)  # Includes committed WAL data; raw main-file copying would lose it.
        schema = db.execute("SELECT type,name,sql FROM sqlite_master ORDER BY name").fetchall()
        room = db.execute("SELECT * FROM room_master_table").fetchall()
        before = {t: db.execute(f'SELECT COUNT(*) FROM {t}').fetchone()[0] for t in
                  ('music_tracks', 'media_playbacks', 'media_analysis_runs', 'media_tempo_measurements')}
        db.execute('PRAGMA foreign_keys=ON')
        with db:
            # Clear children explicitly: legacy backups can contain orphaned score rows.
            for table in ('media_analysis_scores', 'media_analysis_runs', 'media_tempo_measurements',
                          'media_aggregate_scores', 'media_playbacks', 'music_tracks'):
                db.execute(f'DELETE FROM {table}')
            for table, rows in (('music_tracks', tracks.values()), ('media_playbacks', links.values())):
                for row in rows:
                    columns = ','.join(row)
                    placeholders = ','.join('?' for _ in row)
                    db.execute(f'INSERT INTO {table} ({columns}) VALUES ({placeholders})', tuple(row.values()))
            assert not db.execute('PRAGMA foreign_key_check').fetchall()
            assert db.execute('PRAGMA integrity_check').fetchone() == ('ok',)
            for table in ('media_analysis_runs', 'media_analysis_scores', 'media_tempo_measurements', 'media_aggregate_scores'):
                assert db.execute(f'SELECT COUNT(*) FROM {table}').fetchone()[0] == 0
            assert db.execute('SELECT SUM(playbackCount) FROM music_tracks').fetchone()[0] == expected_count
            assert db.execute('SELECT SUM(playCount) FROM media_playbacks').fetchone()[0] == expected_count
            assert db.execute('SELECT * FROM room_master_table').fetchall() == room
            assert db.execute("SELECT type,name,sql FROM sqlite_master ORDER BY name").fetchall() == schema
        db.execute('PRAGMA wal_checkpoint(TRUNCATE)')
        db.execute('PRAGMA journal_mode=DELETE')  # Deploy a self-contained file, not a WAL pair.
        return dict(before=before, histories=len(records), playlistEntries=entries,
                    tracks=len(tracks), historyTrackLinks=len(links), playCount=expected_count,
                    analysisRuns=0, bpmMeasurements=0, integrity='ok')
    finally:
        db.close()
        src.close()


if __name__ == '__main__':
    print(json.dumps(rebuild(*sys.argv[1:]), ensure_ascii=False, indent=2))
