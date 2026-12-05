import csv
import unittest
from pathlib import Path

import numpy as np

from experiment import (GENERIC_INDICES, MOOD_INDICES, MOOD_NAMES, audio_asof,
                        context_features, fit_model, metrics, normalize, predict, rank)


class ExperimentTest(unittest.TestCase):
    def session(self, sid, start=1_700_000_000_000, **updates):
        result=dict(id=sid,start=start,end=start+1000,startLat=37.5,startLon=127.,
                    weather='맑음',temperature=20.,plays={'a':1})
        result.update(updates)
        return result

    def test_class_indices_match_bundled_model(self):
        path=Path(__file__).resolve().parents[2]/'modules/music/src/main/assets/yamnet/yamnet_class_map.csv'
        with path.open() as handle:
            labels={int(r['index']):r['display_name'] for r in csv.DictReader(handle)}
        self.assertEqual([labels[int(i)] for i in GENERIC_INDICES],['Speech','Music'])
        self.assertEqual([labels[int(i)] for i in MOOD_INDICES],[m+' music' for m in MOOD_NAMES])

    def test_asof_excludes_future_and_overwrites_mood(self):
        source=dict(runs=[dict(id='old',trackId='a',analyzedAtEpochMs=10),
                          dict(id='future',trackId='a',analyzedAtEpochMs=20)],
                    scores={'old':[('SOUND',271,.9),('MOOD',271,.2),('SOUND',100,.4)],
                            'future':[('MOOD',271,1.),('SOUND',101,1.)]})
        vectors,audit=audio_asof(source,20)
        self.assertAlmostEqual(vectors['a'][271],.2)
        self.assertAlmostEqual(vectors['a'][100],.4)
        self.assertEqual(vectors['a'][101],0)
        self.assertEqual(audit['latest_run_ms'],10)

    def test_top20_preserves_zero_fill_and_separate_moods(self):
        source=dict(runs=[dict(id='one',trackId='a',analyzedAtEpochMs=1)],
                    scores={'one':[('SOUND',i,1-i/100) for i in range(25)]+[('MOOD',271,.01)]})
        vector=audio_asof(source,2)[0]['a']
        self.assertEqual(np.count_nonzero(vector),21)
        self.assertEqual(vector[20],0)
        self.assertEqual(vector[271],.01)

    def test_missing_context_is_finite_and_flagged(self):
        x=context_features(self.session('a',startLat=None,startLon=None,temperature=None,weather=None))
        self.assertTrue(np.isfinite(x).all())
        self.assertEqual(x[2],1); self.assertEqual(x[6],1); self.assertEqual(x[-1],1)

    def test_hour_encoding_wraps_midnight(self):
        # 14:59 and 15:01 UTC are 23:59 and 00:01 KST.
        a=self.session('a',start=1700060340000)
        b=self.session('b',start=a['start']+120000)
        self.assertLess(np.linalg.norm(context_features(a)[3:5]-context_features(b)[3:5]),.02)

    def test_kernel_learns_context_dependent_targets(self):
        a=np.zeros(521);a[271]=1
        b=np.zeros(521);b[272]=1
        first=self.session('a',plays={'a':1},temperature=0)
        second=self.session('b',plays={'b':1},temperature=40)
        model=fit_model([first,second],{'a':a,'b':b},.01,1)
        self.assertGreater(predict(model,first)[271],predict(model,first)[272])
        self.assertGreater(predict(model,second)[272],predict(model,second)[271])

    def test_metrics_include_unseen_positives(self):
        result=metrics(['a'],{'a':1,'new':1},['a'])
        self.assertEqual(result['recall_at_3'],.5)
        self.assertEqual(result['catalog_coverage'],.5)
        self.assertEqual(result['known_recall_at_3'],1)

    def test_query_playlist_does_not_influence_prediction(self):
        audio=np.zeros(521);audio[271]=1
        training=self.session('train')
        model=fit_model([training],{'a':audio},1,1)
        first=self.session('query',start=training['end']+10000,plays={'a':1})
        changed={**first,'plays':{'hidden_future_song':999}}
        self.assertEqual(rank(first,model,{'a':audio},['a','b'],[training],0),
                         rank(changed,model,{'a':audio},['a','b'],[training],0))

    def test_zero_vectors_stay_finite(self):
        np.testing.assert_array_equal(normalize(np.zeros(521)),np.zeros(521))


if __name__=='__main__':
    unittest.main()
