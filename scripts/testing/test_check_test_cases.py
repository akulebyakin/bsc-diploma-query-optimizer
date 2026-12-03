"""Tests of check-test-cases.py: python3 -m unittest discover -s scripts/testing -p 'test_*.py'"""
import importlib.util
import tempfile
import unittest
from pathlib import Path

_SPEC = importlib.util.spec_from_file_location('check_test_cases', Path(__file__).with_name('check-test-cases.py'))
ctc = importlib.util.module_from_spec(_SPEC)
_SPEC.loader.exec_module(ctc)


def case(cid='TC-AUTH-01', typ='positive', smoke='no', result='PASS', evidence='cycle 2, run', auto='manual',
         reqs='US7.2', risks='R04', priority='P1', steps=True):
    rows = {'Priority': priority, 'Smoke': smoke, 'Type': typ, 'Technique': 'EP', 'Requirements': reqs,
            'Risks': risks, 'Expected result from': 'OpenAPI', 'Automated by': auto, 'Cycle 0': '-',
            'Last result': result, 'Evidence': evidence}
    text = [f'## {cid} Title of the case', '', '| Field | Value |', '|---|---|']
    text += [f'| {k} | {v} |' for k, v in rows.items()]
    text += ['', '**Preconditions:** none.', '', '**Steps:**']
    text += ['1. Do it.'] if steps else []
    text += ['', '**Expected result:** it works.', '']
    return '\n'.join(text)


class CheckTestCasesTest(unittest.TestCase):

    def parse(self, *blocks, name='TC-AUTH.md'):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / name
            path.write_text('# TC-AUTH\n\n' + '\n'.join(blocks), encoding='utf-8')
            return ctc.parse_file(path)

    def errors_of(self, *blocks, root=None):
        cases = self.parse(*blocks)
        return [e for e in ctc.check(cases, root or ctc.ROOT) if not e.startswith('catalogue:')]

    def test_a_complete_case_has_no_errors(self):
        parsed = self.parse(case())
        self.assertEqual(1, len(parsed))
        self.assertEqual('TC-AUTH-01', parsed[0]['id'])
        self.assertEqual(1, parsed[0]['steps'])
        self.assertEqual([], self.errors_of(case()))

    def test_values_outside_their_sets_are_reported(self):
        errors = self.errors_of(case(typ='happy', smoke='maybe', result='OK', priority='P5'))
        self.assertTrue(any('Type "happy"' in e for e in errors))
        self.assertTrue(any('Smoke "maybe"' in e for e in errors))
        self.assertTrue(any('Last result "OK"' in e for e in errors))
        self.assertTrue(any('Priority "P5"' in e for e in errors))

    def test_duplicate_ids_and_unknown_requirements_and_risks(self):
        errors = self.errors_of(case(), case(reqs='US9.9', risks='R99'))
        self.assertIn('TC-AUTH-01: id used twice', errors)
        self.assertIn('TC-AUTH-01: unknown requirement "US9.9"', errors)
        self.assertIn('TC-AUTH-01: unknown risk "R99"', errors)

    def test_missing_steps_are_reported(self):
        self.assertIn('TC-AUTH-01: no numbered step', self.errors_of(case(steps=False)))

    def test_automated_paths_must_exist(self):
        with tempfile.TemporaryDirectory() as tmp:
            Path(tmp, 'a').mkdir()
            Path(tmp, 'a', 'Real.java').write_text('')
            ok = self.errors_of(case(auto='`a/Real.java` (method)'), root=Path(tmp))
            bad = self.errors_of(case(auto='`a/Missing.java`'), root=Path(tmp))
        self.assertEqual([], ok)
        self.assertIn('TC-AUTH-01: automated test a/Missing.java does not exist', bad)

    def test_not_executed_needs_a_reason_and_fail_needs_a_defect(self):
        self.assertIn('TC-AUTH-01: NOT EXECUTED needs a reason in "Evidence"',
                      self.errors_of(case(result='NOT EXECUTED', evidence='pending')))
        self.assertEqual([], self.errors_of(case(result='NOT EXECUTED', evidence='needs a VM, not available')))
        self.assertIn('TC-AUTH-01: FAIL needs a defect id (DEF-nn or E2E-n) in "Evidence"',
                      self.errors_of(case(result='FAIL', evidence='broken')))
        self.assertEqual([], self.errors_of(case(result='FAIL', evidence='DEF-12')))

    def test_a_case_in_the_wrong_file_is_reported(self):
        cases = self.parse(case(cid='TC-PRJ-01'), name='TC-AUTH.md')
        self.assertIn('TC-PRJ-01: in TC-AUTH.md, expected TC-PRJ.md', ctc.check(cases))

    def test_catalogue_size_limits(self):
        blocks = [case(cid=f'TC-AUTH-{i:02d}', typ='negative' if i <= 10 else 'boundary' if i <= 18 else 'positive',
                       smoke='yes' if i <= 8 else 'no') for i in range(1, 46)]
        cases = self.parse(*blocks)
        self.assertEqual([], [e for e in ctc.check(cases) if e.startswith('catalogue:')])
        too_few = self.parse(*blocks[:44])
        self.assertIn('catalogue: cases = 44, expected 45..60', ctc.check(too_few))

    def test_index_lists_every_case_with_totals(self):
        cases = self.parse(case(), case(cid='TC-AUTH-02', smoke='yes', typ='negative'))
        text = ctc.index(cases)
        self.assertIn('2 cases: 1 smoke, 1 positive, 1 negative, 0 boundary; 0 with an automated test.', text)
        self.assertIn('| [TC-AUTH-02](TC-AUTH.md#tc-auth-02-title-of-the-case) |', text)

    def test_the_repository_catalogue_passes(self):
        cases = ctc.parse_catalogue(ctc.DEFAULT_DIR)
        self.assertEqual([], ctc.check(cases))


if __name__ == '__main__':
    unittest.main()
