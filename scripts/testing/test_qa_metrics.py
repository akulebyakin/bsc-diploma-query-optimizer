"""Tests of qa-metrics.py: python3 -m unittest discover -s scripts/testing -p 'test_*.py'"""
import importlib.util
import json
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

_SPEC = importlib.util.spec_from_file_location('qa_metrics', Path(__file__).with_name('qa-metrics.py'))
qm = importlib.util.module_from_spec(_SPEC)
_SPEC.loader.exec_module(qm)


def write(path: Path, text: str) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding='utf-8')
    return path


SUITE = """<testsuite name="{name}" tests="{tests}" failures="{failures}" errors="0" skipped="{skipped}" time="1.5">
  <testcase classname="{name}" name="ok"/>
  {failed}
</testsuite>"""


class InputsTest(unittest.TestCase):

    def test_junit_reports_add_up_and_name_failed_tests(self):
        with tempfile.TemporaryDirectory() as tmp:
            d = Path(tmp)
            write(d / 'TEST-a.xml', SUITE.format(name='A', tests=3, failures=1, skipped=1,
                                                failed='<testcase classname="A" name="bad"><failure/></testcase>'))
            write(d / 'TEST-b.xml', SUITE.format(name='B', tests=2, failures=0, skipped=0, failed=''))
            t = qm.junit_reports(d)
        self.assertEqual((5, 1, 0, 1, 2), (t['tests'], t['failures'], t['errors'], t['skipped'], t['classes']))
        self.assertEqual(3.0, t['time'])
        self.assertEqual(['A.bad'], t['failed'])

    def test_java_results_read_only_the_given_modules_from_target_or_a_saved_copy(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            write(root / 'm1/target/surefire-reports/TEST-x.xml', SUITE.format(name='X', tests=1, failures=0, skipped=0, failed=''))
            write(root / 'm2/failsafe/TEST-y.xml', SUITE.format(name='Y', tests=4, failures=0, skipped=0, failed=''))
            write(root / 'removed/target/surefire-reports/TEST-z.xml', SUITE.format(name='Z', tests=9, failures=0, skipped=0, failed=''))
            r = qm.java_results(root, ['m1', 'm2'])
        self.assertEqual({'m1', 'm2'}, set(r))
        self.assertEqual(1, r['m1']['unit']['tests'])
        self.assertEqual(4, r['m2']['integration']['tests'])

    def test_jacoco_groups_and_total(self):
        csv = ('GROUP,PACKAGE,CLASS,INSTRUCTION_MISSED,INSTRUCTION_COVERED,BRANCH_MISSED,BRANCH_COVERED,LINE_MISSED,'
               'LINE_COVERED,COMPLEXITY_MISSED,COMPLEXITY_COVERED,METHOD_MISSED,METHOD_COVERED\n'
               'a,p,C1,0,0,1,3,2,8,0,0,0,0\n'
               'b,p,C2,0,0,0,0,0,10,0,0,0,0\n')
        with tempfile.TemporaryDirectory() as tmp:
            j = qm.jacoco(write(Path(tmp) / 'j.csv', csv))
        self.assertEqual(0.8, j['a']['lines'])
        self.assertEqual(0.75, j['a']['branches'])
        self.assertEqual({'lines': 0.9, 'linesCovered': 18, 'linesTotal': 20, 'branches': 0.75}, j['total'])

    def test_pit_score_and_strength(self):
        xml = ('<mutations>' + '<mutation status="KILLED"/>' * 6 + '<mutation status="SURVIVED"/>' * 2
               + '<mutation status="NO_COVERAGE"/>' * 2 + '</mutations>')
        with tempfile.TemporaryDirectory() as tmp:
            p = qm.pit(write(Path(tmp) / 'mutations.xml', xml))
        self.assertEqual((10, 6, 2), (p['mutations'], p['killed'], p['noCoverage']))
        self.assertEqual(0.6, p['score'])
        self.assertEqual(0.75, p['strength'])

    def test_markdown_table_rows(self):
        text = 'intro\n\n| Id | Name |\n|---|---|\n| DEF-01 | a |\n| DEF-02 | b |\n\nafter\n| Id | Other |\n'
        with tempfile.TemporaryDirectory() as tmp:
            rows = qm.table_rows(write(Path(tmp) / 't.md', text), 'Id')
        self.assertEqual([{'Id': 'DEF-01', 'Name': 'a'}, {'Id': 'DEF-02', 'Name': 'b'}], rows)


class MetricsTest(unittest.TestCase):

    def test_cycle_totals_and_pass_rate(self):
        cycle = {'java': {'m': {'unit': {'tests': 10, 'failures': 1, 'errors': 0, 'skipped': 2, 'time': 3.0}}},
                 'vitest': {'tests': 5, 'failed': 0},
                 'playwright': {'passed': 4, 'failed': 1, 'flaky': 0, 'skipped': 7, 'seconds': 9.0},
                 'newman': {'assertions': 20, 'assertionsFailed': 0, 'seconds': 1.0}}
        t = qm.cycle_totals(cycle)
        self.assertEqual(8, t['suites']['java-unit']['executed'])
        self.assertEqual(8 + 5 + 5 + 20, t['executed'])
        self.assertEqual(2, t['failed'])
        self.assertEqual(round(36 / 38, 4), t['passRate'])

    def test_defect_metrics_leakage_counts_product_defects_found_after_merge(self):
        d = lambda i, typ, stage, sev='Minor', status='Closed', risk='R01': {
            'Id': i, 'Type': typ, 'Stage': stage, 'Severity': sev, 'Status': status, 'Risk': risk}
        defects = [d('DEF-01', 'product', 'system', 'Critical'), d('DEF-02', 'product', 'pre-merge'),
                   d('DEF-03', 'product', 'post-merge'), d('DEF-04', 'product', 'pre-merge'),
                   d('DEF-05', 'test', 'system'), d('DEF-06', 'environment', 'post-merge', status='Open')]
        m = qm.defect_metrics(defects, kloc=2.0)
        self.assertEqual(4, m['product'])
        self.assertEqual(0.5, m['leakagePreMerge'])
        self.assertEqual(['DEF-01', 'DEF-03'], m['leakedProduct'])
        self.assertEqual(2.0, m['densityPerKloc'])
        self.assertEqual(round(5 / 6, 4), m['closedShare'])

    def test_ci_runs_are_classified_by_the_hand_list_first(self):
        causes = {'1': {'class': 'mixed'}}
        self.assertEqual('success', qm.classify_run({'id': 3, 'conclusion': 'success', 'failedJobs': []}, causes))
        self.assertEqual('mixed', qm.classify_run({'id': 1, 'conclusion': 'failure', 'failedJobs': ['java']}, causes))
        self.assertEqual('infra', qm.classify_run({'id': 2, 'conclusion': 'failure',
                                                   'failedJobs': ['image-scan (Trivy)']}, causes))
        self.assertEqual('unclassified', qm.classify_run({'id': 4, 'conclusion': 'failure', 'failedJobs': ['web']}, causes))

    def test_traceability_counts_must_and_nfr(self):
        text = ('| Requirement | Priority | Title | Test cases | Automated tests | Cycle 2 | Defects |\n|---|---|---|---|---|---|---|\n'
                '| US1.1 | Must | a | TC-ING-07 | `x` | PASS | - |\n'
                '| US1.3 | Should | b | - | - | - | - |\n'
                '| NFR1 | NFR | c | - | - | NOT EXECUTED | - |\n')
        with tempfile.TemporaryDirectory() as tmp:
            t = qm.traceability(write(Path(tmp) / 't.md', text))
        self.assertEqual({'total': 1, 'withCases': 1, 'withAutomated': 1, 'passed': 1}, t['must'])
        self.assertEqual(3, t['all']['total'])
        self.assertEqual(['US1.3', 'NFR1'], t['uncovered'])


class ChartsTest(unittest.TestCase):

    def test_charts_are_well_formed_svg_with_escaped_labels(self):
        for text in (qm.hbars([('a <b>', [1, 2])], [('x', '#000'), ('y', '#111')], 'T & U'),
                     qm.columns(['l1', 'l2'], [('s', '#000', [1, 0])], 'C', marks=['', 'x']),
                     qm.scatter_risk([('R01', 20, 1)], 'R')):
            root = ET.fromstring(text)
            self.assertTrue(root.tag.endswith('svg'))
        self.assertIn('a &lt;b&gt;', qm.hbars([('a <b>', [1])], [('x', '#000')], 't'))


if __name__ == '__main__':
    unittest.main()
