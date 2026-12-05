import unittest
from threshold_sweep import evaluate


def fixture():
    cases = [dict(id='p', gold=['a']), dict(id='n', gold=[])]
    results = []
    for mode in ['FLAT', 'CONDITIONAL_HIERARCHY']:
        for case in cases:
            results.append(dict(case=case['id'], mode=mode, selected=['a', 'b'], candidates=[
                dict(ids=['a'], score=.6), dict(ids=['b'], score=.45)]))
    return dict(complete=True, k=3, minSimilarity=.4, fixture=dict(cases=cases), results=results,
                embeddingConsistency=dict(repeatMaxDelta=0, interleavedMaxDelta=0, differentInputMaxDelta=.1))


class ReplayTest(unittest.TestCase):
    def test_denominators_empty_predictions_and_negative_false_positives(self):
        summary, _ = evaluate(fixture(), [.4, .5, .7])
        rows = {r['threshold']: r for r in summary if r['mode'] == 'FLAT'}
        self.assertEqual(rows[.4]['positiveMacroPrecisionAtK'], 1/3)
        self.assertEqual(rows[.4]['allQueryMicroReturnedPrecision'], .25)
        self.assertEqual(rows[.5]['positiveMacroRecallAtK'], 1)
        self.assertEqual(rows[.5]['negativeFalseRetrievalRate'], 1)
        self.assertEqual(rows[.7]['negativeFalseRetrievalRate'], 0)
        self.assertEqual(rows[.7]['positiveEmptyRate'], 1)
        self.assertIsNone(rows[.7]['allQueryMicroReturnedPrecision'])

    def test_baseline_must_reproduce_saved_selection(self):
        raw = fixture(); raw['results'][0]['selected'] = ['b']
        with self.assertRaises(ValueError): evaluate(raw, [.4])

    def test_merged_claims_are_not_silently_treated_as_single_facts(self):
        raw = fixture()
        for result in raw['results']: result['candidates'][0]['ids'] = ['a', 'c']
        with self.assertRaises(ValueError): evaluate(raw, [.4])

class FrozenSelectionTest(unittest.TestCase):
    def test_recall_guard_precedes_precision_and_threshold_tie_break(self):
        from frozen_thresholds import select
        rows=[]
        for threshold, recall, fpr, precision in [(.4,.9,1,.3),(.5,.9,0,.6),(.6,.9,0,.6),(.7,.5,0,1)]:
            rows.append(dict(mode='FLAT',threshold=threshold,positiveMacroRecallAtK=recall,
                negativeFalseRetrievalRate=fpr,allQueryMicroReturnedPrecision=precision))
        self.assertEqual(select(rows),{'FLAT':.5})
