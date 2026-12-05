# Offline contextual music recommendation experiment

Requires Python 3.9+ and NumPy. Reads SQLite through a read-only transaction. Keep generated models and reports in ignored `local-backups/`: they contain private listening history and locations.

```sh
python3 -m unittest discover -s tools/music_ranker -p 'test_*.py'
python3 tools/music_ranker/experiment.py \
  --database /absolute/path/to/consistent/snapshot/app.db \
  --output local-backups/music-ranker-experiment
```

The snapshot must include its matching WAL when applicable. This tool never modifies it.

## Model and evaluation

Music-linked walks are split chronologically, keeping each walk together: the first ceiling(60%) for training, half the remainder for validation, the rest for test. Overlapping sessions across split boundaries are rejected. For the current 21-walk snapshot this is 13/4/4.

An RBF kernel ridge model learns context-conditioned 521-dimensional audio-score targets. Context comprises the first route coordinate, cyclic walk-start hour in KST, stored weather, continuous temperature and missing-value indicators. This is a small supervised audio-profile model, not a preference ranker trained on exposed recommendations. Each training walk contributes one target, averaging analyzed track scores with observed-play-count weights.

Inference selects two moods, keeps tracks whose maximum mood matches either, and takes up to 20 by equal-weight mood and sound cosine similarities. Sound comparison excludes the six mood dimensions and generic Speech/Music. Final sorting uses log(1 + historical observed count) plus a validation-selected recency weight. The weight may be negative, zero or positive. Tracks outside the audio pool remain in a history-ranked fallback tail.

The fixed validation grid is alpha in {0.1, 1, 10}, gamma in {0.1, 1}, and recency weight in {-1, 0, 1}. Selection uses validation NDCG@3, then Hit@1, then regularization/neutral-recency tie breakers. Hyperparameters are fixed before final test. The model is refit on train+validation. Its catalog, audio analysis and listening history are frozen before the first test walk; test outcomes never update later test predictions.

Audio aggregates are rebuilt from analysis runs strictly before each fit cutoff, reproducing the stored top-20 SOUND convention and six MOOD scores. Missing classes are zero approximations. Future final aggregate scores, playback counts and held-out playlist outcomes are not input features. The earliest known timestamp defines candidate availability, but historical canonical metadata snapshots are unavailable.

Baselines use the same catalog: popularity, most recent listening, and global audio preference with the same candidate/sort pipeline. Primary metrics include future unseen songs as misses; known-catalog coverage and conditional known-catalog recall are reported separately. A hit means a suggested song occurred anywhere in the held-out walk playlist, not that it was selected in response to a recommendation or was the next song.

Stored weather may have been measured during/at the end of a walk, so this is retrospective evaluation using a weather proxy, not a strict production replay. Small correlated samples, incomplete analysis, canonicalization history and missing exposure/skip data limit conclusions.

## Saved model inference

```sh
python3 tools/music_ranker/predict.py \
  --model local-backups/music-ranker-experiment/model.json \
  --at 2026-10-05T20:00:00+09:00 \
  --latitude 37.476 --longitude 126.960 --weather 흐림 --temperature 22
```

The timestamp must not predate the model cutoff. Omit unavailable context fields. The app is not modified or deployed by either command.
