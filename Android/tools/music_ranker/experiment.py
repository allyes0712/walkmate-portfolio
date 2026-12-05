"""Small, read-only, chronological context -> audio -> listening-history experiment.

Requires NumPy. No app deployment, database writes, or recommendation feedback fabrication.
"""
from __future__ import annotations

import argparse
import collections
import datetime as dt
import json
import math
import sqlite3
from pathlib import Path
from zoneinfo import ZoneInfo

import numpy as np

KST = ZoneInfo('Asia/Seoul')
MOOD_INDICES = np.array([271, 273, 274, 272, 275, 276])
MOOD_NAMES = ['Happy', 'Tender', 'Exciting', 'Sad', 'Angry', 'Scary']
GENERIC_INDICES = np.array([0, 132])  # Speech, Music in the bundled class map.
WEATHERS = ['맑음', '구름많음', '흐림', '비', '눈']
FEATURES = ['east_5km', 'north_5km', 'location_missing', 'hour_sin', 'hour_cos',
            'temperature_10c', 'temperature_missing'] + ['weather_'+w for w in WEATHERS] + ['weather_other', 'weather_missing']


def stamp(ms):
    return dt.datetime.fromtimestamp(ms / 1000, KST).isoformat(timespec='seconds')


def normalize(x):
    norm = np.linalg.norm(x, axis=-1, keepdims=True)
    return np.divide(x, norm, out=np.zeros_like(x, dtype=float), where=norm > 0)


def context_features(session):
    # Beginning of the route, not a future route midpoint or whole-route alias membership.
    lat, lon = session['startLat'], session['startLon']
    loc_missing = lat is None or lon is None or not math.isfinite(lat) or not math.isfinite(lon)
    when = dt.datetime.fromtimestamp(session['start'] / 1000, KST)
    hour = when.hour + when.minute / 60 + when.second / 3600
    t = session['temperature']
    t_missing = t is None or not math.isfinite(t)
    weather = (session['weather'] or '').strip()
    return np.array([
        0 if loc_missing else (lon-127) * 111195.08 * math.cos(math.radians(37)) / 5000,
        0 if loc_missing else (lat-37) * 111195.08 / 5000,
        float(loc_missing), math.sin(2*math.pi*hour/24), math.cos(2*math.pi*hour/24),
        0 if t_missing else (t-20)/10, float(t_missing),
        *[float(weather == w) for w in WEATHERS],
        float(bool(weather) and weather not in WEATHERS), float(not weather)
    ])


def rbf(x, y, gamma):
    distance = np.sum((x[:, None, :] - y[None, :, :])**2, axis=2)
    return np.exp(-gamma * distance)


def fit_model(sessions, audio, alpha, gamma):
    xs, ys, used = [], [], []
    for session in sessions:
        observed = [(audio[t], count) for t, count in session['plays'].items()
                    if t in audio and np.linalg.norm(audio[t]) > 0]
        if not observed:
            continue
        # A target describes the recorded playlist's sound; it is not a click/like label.
        vectors, weights = zip(*observed)
        target = np.average(np.stack(vectors), axis=0, weights=weights)
        xs.append(context_features(session)); ys.append(target); used.append(session['id'])
    if not xs:
        raise ValueError('No training sessions with audio analysis available before cutoff')
    x, y = np.stack(xs), np.stack(ys)
    dual = np.linalg.solve(rbf(x, x, gamma) + alpha*np.eye(len(x)), y)
    return dict(x=x, dual=dual, alpha=alpha, gamma=gamma, session_ids=used,
                global_target=y.mean(axis=0))


def predict(model, session):
    target = rbf(context_features(session)[None, :], model['x'], model['gamma']) @ model['dual']
    target = np.maximum(target[0], 0)
    return target if np.linalg.norm(target) > 1e-12 else model['global_target'].copy()


def read_source(path):
    connection = sqlite3.connect(path.resolve().as_uri()+'?mode=ro', uri=True)
    connection.row_factory = sqlite3.Row
    connection.execute('BEGIN')
    tracks = {r['id']:dict(r) for r in connection.execute('SELECT id,title,artist,startedAtEpochMs FROM music_tracks')}
    histories = {r['id']:dict(r) for r in connection.execute('SELECT id,timestamp,weather,temperature FROM history_records')}
    starts = {}
    for r in connection.execute('SELECT historyId,latitude,longitude FROM history_route_points ORDER BY historyId,position'):
        starts.setdefault(r['historyId'], (r['latitude'], r['longitude']))
    sessions = {}
    for r in connection.execute("SELECT * FROM media_playbacks WHERE contextType='WALK' AND historyId IS NOT NULL AND observedPlayCount>0"):
        hid = r['historyId']
        h = histories[hid]
        session = sessions.setdefault(hid, dict(id=hid,start=r['startedAtEpochMs'],end=r['endedAtEpochMs'] or h['timestamp'],
            weather=h['weather'],temperature=h['temperature'],startLat=starts.get(hid,(None,None))[0],
            startLon=starts.get(hid,(None,None))[1],plays={}))
        session['start'] = min(session['start'], r['startedAtEpochMs'])
        session['end'] = max(session['end'], r['endedAtEpochMs'] or h['timestamp'])
        session['plays'][r['trackId']] = session['plays'].get(r['trackId'],0)+r['observedPlayCount']
    runs = [dict(r) for r in connection.execute('SELECT id,trackId,analyzedAtEpochMs FROM media_analysis_runs')]
    scores = collections.defaultdict(list)
    for r in connection.execute('SELECT analysisId,scoreType,classIndex,score FROM media_analysis_scores'):
        if math.isfinite(r['score']) and 0 <= r['classIndex'] < 521:
            scores[r['analysisId']].append((r['scoreType'],r['classIndex'],r['score']))
    connection.close()
    return dict(tracks=tracks,sessions=sorted(sessions.values(),key=lambda s:(s['start'],s['id'])),runs=runs,scores=scores)


def audio_asof(source, cutoff):
    """Reproduce top-20 SOUND aggregates and all six MOOD scores, without future runs."""
    sums = collections.defaultdict(lambda:collections.defaultdict(float))
    counts = collections.Counter()
    used_times = []
    for run in source['runs']:
        if run['analyzedAtEpochMs'] >= cutoff:
            continue
        counts[run['trackId']] += 1
        used_times.append(run['analyzedAtEpochMs'])
        for kind, index, score in source['scores'][run['id']]:
            sums[run['trackId']][kind,index] += score
    result = {}
    for tid, entries in sums.items():
        vector = np.zeros(521)
        sounds = sorted(((index,value/counts[tid]) for (kind,index),value in entries.items() if kind=='SOUND'),key=lambda item:(-item[1],item[0]))[:20]
        for index, value in sounds:
            vector[index] = value
        for index in MOOD_INDICES:
            # Separate mood scores overwrite any same-index SOUND score; no double counting.
            vector[index] = entries.get(('MOOD',int(index)),0)/counts[tid]
        result[tid] = vector
    return result, dict(analysis_runs=len(used_times),latest_run_ms=max(used_times,default=None),analyzed_tracks=len(result))


def history_signals(sessions):
    counts = collections.Counter(); last = {}
    for s in sessions:
        for tid,count in s['plays'].items():
            counts[tid] += count
            last[tid] = max(s['end'],last.get(tid,0))
    return counts,last


def rank(session, model, audio, catalog, past, recency_weight, method='model'):
    counts,last = history_signals(past)
    def history_score(tid):
        recent = math.exp(-(session['start']-last[tid])/86400000/30) if tid in last else 0
        return math.log1p(counts[tid]) + recency_weight*recent
    if method == 'popular':
        return sorted(catalog,key=lambda t:(-counts[t],t)), [], []
    if method == 'recent':
        return sorted(catalog,key=lambda t:(-last.get(t,0),-counts[t],t)), [], []
    target = predict(model,session) if method=='model' else model['global_target']
    mood_target = normalize(target[MOOD_INDICES])
    moods = sorted(range(6),key=lambda i:(-mood_target[i],i))[:2]
    # Exclude generic Music/Speech and the six mood classes from the sound similarity block.
    mask = np.ones(521,dtype=bool); mask[MOOD_INDICES] = False; mask[GENERIC_INDICES] = False
    sound_target = normalize(target[mask])
    eligible = []
    for tid in catalog:
        vector = audio.get(tid)
        if vector is None or vector[MOOD_INDICES].max() <= 0:
            continue
        # Include tied maximum labels if any agrees with the target moods.
        candidate_moods = vector[MOOD_INDICES]
        if not any(candidate_moods[i] == candidate_moods.max() for i in moods):
            continue
        affinity = .5*float(normalize(candidate_moods) @ mood_target) + .5*float(normalize(vector[mask]) @ sound_target)
        eligible.append((tid,affinity))
    eligible.sort(key=lambda item:(-item[1],item[0]))
    pool = eligible[:20]
    ranked = sorted(pool,key=lambda item:(-history_score(item[0]),-item[1],item[0]))
    ids = [tid for tid,_ in ranked]
    # Keep all known tracks retrievable; unknown audio goes into a historical fallback tail.
    ids += sorted(set(catalog)-set(ids),key=lambda tid:(-history_score(tid),tid))
    return ids, [MOOD_NAMES[i] for i in moods], [tid for tid,_ in pool]


def metrics(ranked, positives, catalog, k=3):
    relevant = set(positives)
    known = relevant & set(catalog)
    hits = len(set(ranked[:k]) & relevant)
    dcg = sum(1/math.log2(i+2) for i,tid in enumerate(ranked[:k]) if tid in relevant)
    ideal = sum(1/math.log2(i+2) for i in range(min(k,len(relevant))))
    return dict(hit_at_1=float(bool(ranked) and ranked[0] in relevant),
                hit_at_3=float(hits>0),recall_at_3=hits/len(relevant) if relevant else 0,
                ndcg_at_3=dcg/ideal if ideal else 0,
                catalog_coverage=len(known)/len(relevant) if relevant else 0,
                known_recall_at_3=hits/len(known) if known else None)


def evaluate(queries, model, source, audio, catalog, past, recency_weight, method):
    rows = []
    for q in queries:
        ranked,moods,pool = rank(q,model,audio,catalog,past,recency_weight,method)
        rows.append(dict(history_id=q['id'],start=stamp(q['start']),moods=moods,candidate_pool_size=len(pool),
            true_track_count=len(q['plays']),known_positive_count=len(set(q['plays']) & set(catalog)),
            top3=[dict(track_id=tid,title=source['tracks'][tid]['title'],artist=source['tracks'][tid]['artist'],
                       observed=tid in q['plays']) for tid in ranked[:3]],
            metrics=metrics(ranked,q['plays'],catalog)))
    keys=list(rows[0]['metrics'])
    average={key:float(np.mean([r['metrics'][key] for r in rows if r['metrics'][key] is not None]))
             if any(r['metrics'][key] is not None for r in rows) else None for key in keys}
    return dict(mean=average,sessions=rows)


def summarize_split(sessions):
    return dict(sessions=len(sessions),start=stamp(sessions[0]['start']),end=stamp(sessions[-1]['end']),
                observed_plays=sum(sum(s['plays'].values()) for s in sessions),history_ids=[s['id'] for s in sessions])


def run(database, output):
    source=read_source(database); sessions=source['sessions']
    if len(sessions)<10:
        raise ValueError('At least ten distinct music-linked sessions are needed for this experiment')
    train_n=math.ceil(len(sessions)*.6); val_n=(len(sessions)-train_n)//2
    train=sessions[:train_n]; validation=sessions[train_n:train_n+val_n]; test=sessions[train_n+val_n:]
    assert max(s['end'] for s in train)<validation[0]['start']
    assert max(s['end'] for s in train+validation)<test[0]['start']
    assert not (set(s['id'] for s in train)&set(s['id'] for s in validation+test))
    cutoff=validation[0]['start']; audio,audit=audio_asof(source,cutoff)
    catalog=sorted(t for t,r in source['tracks'].items() if r['startedAtEpochMs']<cutoff)
    trials=[]
    # A small, predeclared search; test labels are never used to choose these settings.
    for alpha in [.1,1.,10.]:
        for gamma in [.1,1.]:
            model=fit_model(train,audio,alpha,gamma)
            for recency in [-1.,0.,1.]:
                evaluation=evaluate(validation,model,source,audio,catalog,train,recency,'model')
                trials.append(dict(alpha=alpha,gamma=gamma,recency_weight=recency,validation=evaluation['mean']))
    # Prefer stronger regularization and neutral recency on validation metric ties.
    selected=max(trials,key=lambda t:(t['validation']['ndcg_at_3'],t['validation']['hit_at_1'],t['alpha'],-abs(t['recency_weight']),-t['gamma']))
    val_model=fit_model(train,audio,selected['alpha'],selected['gamma'])
    validation_results={method:evaluate(validation,val_model,source,audio,catalog,train,selected['recency_weight'],method)
                        for method in ['popular','recent','global_audio','model']}
    # Refit on train+validation; freeze model, item analysis, catalog and listening history
    # for ALL test queries. Test outcomes cannot update subsequent test recommendations.
    cutoff=test[0]['start']; test_audio,test_audit=audio_asof(source,cutoff)
    test_catalog=sorted(t for t,r in source['tracks'].items() if r['startedAtEpochMs']<cutoff)
    final=fit_model(train+validation,test_audio,selected['alpha'],selected['gamma'])
    test_results={method:evaluate(test,final,source,test_audio,test_catalog,train+validation,selected['recency_weight'],method)
                  for method in ['popular','recent','global_audio','model']}
    report=dict(protocol='chronological grouped holdout; frozen test state; retrospective playlist retrieval',
        source_snapshot='2026-10-04',split={name:summarize_split(group) for name,group in [('train',train),('validation',validation),('test',test)]},
        features=FEATURES,selected=selected,trials=trials,validation=validation_results,test=test_results,
        validation_audio_audit=audit,test_audio_audit=test_audit,
        validation_catalog_size=len(catalog),test_catalog_size=len(test_catalog),
        fit_training_sessions=final['session_ids'],fit_cutoff=stamp(cutoff),
        limitations=[
          '21 small, correlated sessions in this snapshot; test has only four sessions.',
          'Implicit playlist observations, not recommendation exposures, preferences, or precise song timestamps.',
          'Walk-start time and first route point; stored walk weather is a contextual proxy, not an audited start-time weather measurement.',
          'Top-20 SOUND truncation: omitted labels are zero approximations, not measured zero values.',
          'Candidate IDs/metadata use current canonical track identities and earliest observed timestamp; historical catalog snapshots are unavailable.',
          'Unseen future tracks count as misses in primary metrics; known-catalog coverage is reported separately.',
          'Audio score vectors are uncalibrated model scores, not mutually exclusive mood probabilities.',
          'This model predicts context-conditioned audio characteristics; it is not a trained preference ranker.',
          'No app integration or recommendation deployment performed.'
        ])
    output.mkdir(parents=True,exist_ok=True)
    (output/'report.json').write_text(json.dumps(report,ensure_ascii=False,indent=2))
    # Inference snapshot keeps only training inputs and features, never held-out outcomes.
    (output/'model.json').write_text(json.dumps(dict(version=1,features=FEATURES,mood_indices=MOOD_INDICES.tolist(),
        gamma=final['gamma'],alpha=final['alpha'],x=final['x'].tolist(),dual=final['dual'].tolist(),
        global_target=final['global_target'].tolist(),recency_weight=selected['recency_weight'],
        cutoff_ms=cutoff,catalog=test_catalog,audio={t:v.tolist() for t,v in test_audio.items() if t in test_catalog},
        past=train+validation,tracks={t:source['tracks'][t] for t in test_catalog}),ensure_ascii=False))
    lines=['# Music recommendation experiment','',
      'Local snapshot: 2026-10-04. Context → two moods → audio-similar pool (up to 20) → listening-history sort.',
      '','## Split','', '| Split | Sessions | Start (KST) | End (KST) |','|---|---:|---|---|']
    for name,s in report['split'].items():lines.append(f"| {name} | {s['sessions']} | {s['start']} | {s['end']} |")
    lines+=['','## Final test (never used for tuning)','','| Model | Hit@1 | Hit@3 | Recall@3 | NDCG@3 |','|---|---:|---:|---:|---:|']
    for method,result in test_results.items():
        m=result['mean'];lines.append(f"| {method} | {m['hit_at_1']:.3f} | {m['hit_at_3']:.3f} | {m['recall_at_3']:.3f} | {m['ndcg_at_3']:.3f} |")
    lines+=['','Selected settings: '+json.dumps(selected,ensure_ascii=False),'',
      f"Mean test known-catalog coverage: {test_results['model']['mean']['catalog_coverage']:.3f}",
      '','## Limits','']+['- '+s for s in report['limitations']]
    (output/'report.md').write_text('\n'.join(lines)+'\n')
    print(json.dumps(dict(split={k:v['sessions'] for k,v in report['split'].items()},selected=selected,
        test={k:v['mean'] for k,v in test_results.items()},report=str(output/'report.md')),ensure_ascii=False,indent=2))
    return report


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--database',type=Path,required=True)
    parser.add_argument('--output',type=Path,required=True)
    args=parser.parse_args()
    run(args.database,args.output)
