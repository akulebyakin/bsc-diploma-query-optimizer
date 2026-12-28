import { useEffect } from 'react';
import { useSearchParams } from 'react-router';
import {
  useProjectId,
  useTestedVersions,
  useVersionComparison,
  useVersions,
  useVersionTests,
} from '@/entities/project';
import { VERSIONS } from '@/shared/config/messages';
import { cx } from '@/shared/lib/cx';
import { useDevice } from '@/shared/lib/device';
import { formatDay } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { Chip, EmptyState, InfoTip, InlineError, PageHeader, SelectField, SkeletonRows } from '@/shared/ui';
import {
  choose,
  rowsOf,
  summaryOf,
  testRowsOf,
  testSummaryOf,
  type Choice,
  type Row,
  type Runs,
} from './comparison';
import { Legend, NotTested, WorkList, WorkTable, type Pair } from './Works';
import styles from './VersionsPage.module.css';

const SOURCES: { value: Exclude<Runs, 'VERIFIED'>; label: string }[] = [
  { value: 'TESTS', label: 'Tests' },
  { value: 'APPLICATION', label: 'In use' },
];

const RUNS: readonly Runs[] = ['VERIFIED', 'TESTS', 'APPLICATION'];

/** What one view shows, whichever runs it is made of. */
interface View {
  pair: Pair;
  rows: Row[];
  summary: { title: string; rest: string; slower: boolean };
  evidence: 'MEASURED_IN_USE' | 'TWO_TEST_RUNS' | 'VERIFIED_IN_A_TEST';
  notTested: readonly string[];
}

/** "Versions": what became slower or faster between two versions of the application (ADR 0090, ADR 0093). */
export function VersionsPage() {
  const projectId = useProjectId();
  const [params, setParams] = useSearchParams();
  const device = useDevice();
  const phone = device.widthClass === 'mobile' || device.widthClass === 'watch';
  const versions = useVersions(projectId);
  const pairs = useTestedVersions(projectId);
  const { runs, befores, afters, before, after, tested } = choose(versions.data ?? [], pairs.data ?? [], {
    before: params.get('before'),
    after: params.get('after'),
    runs: RUNS.find((r) => r === params.get('source')) ?? null,
  });
  const loaded = versions.data !== undefined && pairs.data !== undefined;
  const verified = runs === 'VERIFIED';
  const comparison = useVersionComparison(projectId, {
    before: loaded && !verified ? before : null,
    after,
    source: verified ? 'TESTS' : runs,
  });
  const tests = useVersionTests(projectId, verified ? tested : null);
  const shown = verified ? tests : comparison;
  const failed = [versions, pairs, shown].find((query) => query.isError);
  const skeleton = useDelayedFlag(!loaded || (shown.isPending && before !== null));

  const view: View | null = verified
    ? tests.data
      ? {
          pair: tests.data,
          rows: testRowsOf(tests.data),
          summary: testSummaryOf(tests.data),
          evidence: tests.data.evidence,
          notTested: tests.data.notTested,
        }
      : null
    : comparison.data
      ? {
          pair: { before: comparison.data.before.version, after: comparison.data.after.version },
          rows: rowsOf(comparison.data),
          summary: summaryOf(comparison.data),
          evidence: comparison.data.evidence,
          notTested: [],
        }
      : null;

  useEffect(() => {
    document.title = 'Versions - Query Optimizer';
  }, []);

  const pick = (choice: Partial<Choice>) => {
    const next = new URLSearchParams();
    const { runs: source, ...sides } = { before, after, runs, ...choice };
    for (const [key, value] of Object.entries({ ...sides, source })) if (value !== null) next.set(key, value);
    setParams(next, { replace: true });
  };
  const optionsOf = (names: readonly string[]) => names.map((v) => ({ value: v, label: v }));
  const nothingYet = loaded && versions.data.length === 0 && pairs.data.length === 0;

  const selects =
    loaded && !nothingYet ? (
      <div
        className={cx(styles.selects, phone && styles.phoneSelects)}
        role="group"
        aria-label="What to compare"
      >
        {before !== null && after !== null ? (
          <>
            <SelectField
              label="Before"
              value={before}
              options={optionsOf(befores)}
              // the version chosen on the other side changes places with this one; tested pairs have an order
              onChange={(e) =>
                pick({
                  before: e.target.value,
                  after: verified ? null : e.target.value === after ? before : after,
                })
              }
            />
            <SelectField
              label="After"
              value={after}
              options={optionsOf(afters)}
              onChange={(e) =>
                pick({ after: e.target.value, before: e.target.value === before ? after : before })
              }
            />
          </>
        ) : null}
        <SelectField
          label="Runs"
          value={runs}
          options={[
            ...(tested ? [{ value: 'VERIFIED', label: `Test, ${formatDay(tested.lastTestedAt)}` }] : []),
            ...SOURCES,
          ]}
          onChange={(e) => pick({ runs: e.target.value as Runs, before: null, after: null })}
        />
      </div>
    ) : undefined;

  return (
    <>
      <PageHeader title="Versions" actions={phone ? undefined : selects} />
      {phone ? selects : null}
      {failed ? (
        <InlineError noun="versions" onRetry={() => void failed.refetch()} retrying={failed.isFetching} />
      ) : !loaded ? (
        skeleton ? (
          <SkeletonRows rows={5} label="Loading versions" />
        ) : null
      ) : nothingYet ? (
        <section className={styles.empty} aria-labelledby="versions-empty">
          <h2 id="versions-empty">{VERSIONS.EMPTY_TITLE}</h2>
          <p>{VERSIONS.EMPTY_TEXT}</p>
        </section>
      ) : before === null || after === null ? (
        <EmptyState message={after === null ? VERSIONS.NO_RUNS : VERSIONS.ONE_VERSION(after)} />
      ) : !view ? (
        skeleton ? (
          <SkeletonRows rows={5} label="Loading the comparison" />
        ) : null
      ) : view.rows.length === 0 ? (
        <EmptyState message={VERSIONS.NO_WORK} />
      ) : (
        <div className={styles.result} aria-busy={shown.isFetching || undefined}>
          <Overall view={view} />
          {phone ? (
            <>
              <Legend rows={view.rows} />
              <WorkList rows={view.rows} pair={view.pair} />
            </>
          ) : (
            <>
              {[
                { title: 'Look at these first', rows: view.rows.filter(needsLook) },
                { title: 'Nothing to do', rows: view.rows.filter((r) => !needsLook(r)) },
              ].map((g) =>
                g.rows.length ? (
                  <section key={g.title} className={styles.group}>
                    <h2>{`${g.title}: ${g.rows.length}`}</h2>
                    <WorkTable rows={g.rows} pair={view.pair} />
                  </section>
                ) : null,
              )}
              <Legend rows={view.rows} />
            </>
          )}
          <NotTested names={view.notTested} info={VERSIONS.NOT_TESTED} />
        </div>
      )}
    </>
  );
}

const needsLook = ({ outcome }: Row) => outcome.tone === 'danger' || outcome.tone === 'warning';

const EVIDENCE = {
  VERIFIED_IN_A_TEST: { label: 'Verified in a test', tone: 'success', icon: 'check' },
  TWO_TEST_RUNS: { label: 'Two test runs', tone: 'info', icon: 'clock' },
  MEASURED_IN_USE: { label: 'Measured in use', tone: 'info', icon: 'clock' },
} as const;

/** The answer in one line, and how much the numbers prove. */
function Overall({ view: { summary, evidence } }: { view: View }) {
  const { title, rest, slower } = summary;
  return (
    <section className={styles.overall} aria-label="Overall">
      <div className={styles.overallText}>
        <h2 className={cx(styles.overallTitle, slower && styles.slower)}>{title}</h2>
        {rest ? <p>{rest}</p> : null}
      </div>
      <span className={styles.evidence}>
        <Chip {...EVIDENCE[evidence]} />
        <InfoTip label="What this proves">{VERSIONS[evidence]}</InfoTip>
      </span>
    </section>
  );
}
