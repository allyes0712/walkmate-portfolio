import unittest
from build_retrieval_v2 import build, validate, CATEGORIES

class FixtureTest(unittest.TestCase):
    def test_split_integrity_and_balanced_coverage(self):
        fixtures = build()
        validate(fixtures)
        for fixture in fixtures:
            self.assertEqual(len(fixture['memories']), 16)
            self.assertEqual(len(fixture['cases']), 32)
            self.assertEqual(sum(not c['gold'] for c in fixture['cases']), 8)
            for category in CATEGORIES:
                self.assertEqual(sum(c['category']==category for c in fixture['cases']), 4)
            for case in fixture['cases']:
                if case['category']=='multi': self.assertEqual(len(case['gold']), 2)
                if case['category']=='unclassified':
                    memory=next(m for m in fixture['memories'] if m['id']==case['gold'][0])
                    self.assertEqual(memory['l2Key'], '')

    def test_cross_split_leakage_is_rejected(self):
        fixtures=build()
        fixtures[1]['memories'][0]['text']=fixtures[0]['memories'][0]['text']
        with self.assertRaises(AssertionError): validate(fixtures)
