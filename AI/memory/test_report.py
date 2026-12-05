import unittest
from report import summarize, consistency_audit

class MetricsTest(unittest.TestCase):
    def test_policy_comparison_rejects_changed_body_cosine(self):
        raw={'complete':True,'fixture':{'cases':[{'id':'cat'}]},'embeddingConsistency':{'repeatMaxDelta':0,'interleavedMaxDelta':0,'differentInputMaxDelta':.1},'results':[
            {'case':'cat','mode':'FLAT','candidates':[{'ids':['a'],'score':.6}]},
            {'case':'cat','mode':'CONDITIONAL_HIERARCHY','candidates':[{'ids':['a'],'score':.4}]}]}
        self.assertFalse(consistency_audit(raw)['validForMethodComparison'])
        raw['results'][1]['candidates'][0]['score']=.6000001
        self.assertTrue(consistency_audit(raw)['validForMethodComparison'])
        raw['complete']=False
        self.assertFalse(consistency_audit(raw)['validForMethodComparison'])

    def test_recall_denominator_and_negative_queries_are_separate(self):
        data=dict(fixture=dict(cases=[dict(id='positive',gold=['a','b'],required=[['white','흰색'],['구름']],forbidden=[['갈색']]),
                                     dict(id='negative',gold=[],required=[],forbidden=[])]),timings=[],results=[])
        for mode in ['FLAT','L2_INDEX','CONDITIONAL_HIERARCHY']:
            data['results'] += [dict(case='positive',mode=mode,selected=['a','x'],injected=['a'],answer='흰색 구름',answerMs=10),
                                dict(case='negative',mode=mode,selected=[],injected=[],answer='모르겠어',answerMs=10)]
            for r in range(4):
                data['timings'].append(dict(case='positive',mode=mode,round=r,searchMs=2,contextMs=1,totalMs=3,
                                           embeddingQueryCalls=1,embeddingDocumentCalls=0,hierarchyUsed=False))
        _,results=summarize(data)
        for r in results:
            self.assertEqual(.5,r['recall1']);self.assertEqual(.5,r['recall3'])
            self.assertEqual(1,r['strictLexicalAccuracy']);self.assertEqual(1,r['negativeEmpty'])
            self.assertEqual(3,r['warmTotalMeanMs'])

if __name__=='__main__':unittest.main()
