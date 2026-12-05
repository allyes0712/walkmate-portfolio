"""Use the saved offline model; no retraining and no app writes."""
import argparse
import datetime as dt
import json
from pathlib import Path

import numpy as np

from experiment import rank


def load_model(path):
    saved=json.loads(path.read_text())
    if saved['version']!=1:
        raise ValueError('Unsupported model version')
    model={key:saved[key] for key in ['gamma','alpha']}
    model.update({key:np.array(saved[key]) for key in ['x','dual','global_target']})
    return saved,model,{tid:np.array(v) for tid,v in saved['audio'].items()}


def recommend(path,at,latitude=None,longitude=None,weather=None,temperature=None):
    if at.tzinfo is None:
        raise ValueError('--at must include a timezone, e.g. +09:00')
    saved,model,audio=load_model(path)
    start=int(at.timestamp()*1000)
    if start<saved['cutoff_ms']:
        raise ValueError('Query predates model training cutoff')
    if (latitude is not None and not -90<=latitude<=90) or (longitude is not None and not -180<=longitude<=180):
        raise ValueError('Invalid coordinates')
    query=dict(start=start,startLat=latitude,startLon=longitude,weather=weather,temperature=temperature)
    ranked,moods,pool=rank(query,model,audio,saved['catalog'],saved['past'],saved['recency_weight'])
    return dict(moods=moods,audio_candidate_count=len(pool),
        recommendations=[dict(title=saved['tracks'][tid]['title'],artist=saved['tracks'][tid]['artist'],track_id=tid) for tid in ranked[:3]],
        note='Offline snapshot model; historical weather proxy; not validated for deployment.')


if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument('--model',type=Path,required=True);p.add_argument('--at',type=dt.datetime.fromisoformat,required=True)
    p.add_argument('--latitude',type=float);p.add_argument('--longitude',type=float)
    p.add_argument('--weather');p.add_argument('--temperature',type=float)
    a=p.parse_args()
    print(json.dumps(recommend(a.model,a.at,a.latitude,a.longitude,a.weather,a.temperature),ensure_ascii=False,indent=2))
