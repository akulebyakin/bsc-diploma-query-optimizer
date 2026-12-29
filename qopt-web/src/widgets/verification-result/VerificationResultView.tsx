import { Link } from 'react-router';
import { plannedFor, useFixPlan } from '@/entities/fix-plan';
import { useProblem } from '@/entities/problem';
import { can, useCurrentUser } from '@/entities/session';
import { WontFixButton } from '@/features/wont-fix';
import { usePlanFix } from '@/features/plan-fix';
import { DecisionHistory } from '@/features/decide-suggestion';
import type { VerificationResult } from '@/shared/api';
import { I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatCount, formatDuration, formatMs, formatQueries, formatShare } from '@/shared/lib/format';
import { Banner, Button, ButtonLink, CodeLine, Icon, InfoTip, Table, tableStyles } from '@/shared/ui';
import { EvidenceSections } from './EvidenceSections';
import { runsForVerdict } from './next-step';
import { ResultHero } from './ResultHero';
import styles from './VerificationResult.module.css';
import { WholeRequest } from './WholeRequest';

/** One value of the "Numbers" section with what it is compared to. */
function Fact({ label, value, note }: { label: string; value: string; note?: string }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>
        <span className={styles.factValue}>{value}</span>
        {note ? <span className={styles.factNote}>{note}</span> : null}
      </dd>
    </div>
  );
}

function Numbers({ result: r }: { result: VerificationResult }) {
  const queriesBefore = formatQueries(r.before.queriesPerRequest);
  const queriesAfter = formatQueries(r.after.queriesPerRequest);
  return (
    <>
      <dl className={styles.facts}>
        <Fact
          label="Typical request (median)"
          value={formatMs(r.after.medianMs)}
          note={`was ${formatMs(r.before.medianMs)}`}
        />
        <Fact
          label="Slow request (95th percentile)"
          value={formatMs(r.after.p95Ms)}
          note={`was ${formatMs(r.before.p95Ms)}`}
        />
        <Fact
          label="Queries per request"
          value={queriesAfter}
          note={queriesBefore === queriesAfter ? 'no change' : `was ${queriesBefore}`}
        />
        <Fact
          label="Baseline variation"
          value={formatShare(r.baselineCv)}
          note={r.baselineCv > r.cvLimit ? 'high: a busy machine or short runs' : undefined}
        />
      </dl>
      <details className={styles.runs}>
        <summary>
          Measured runs
          <span className={styles.factNote}>{r.measurements.length}</span>
          <Icon name="chevron-down" />
        </summary>
        <Table caption="Measured runs in the order they ran, milliseconds per request">
          <thead>
            <tr>
              <th scope="col">Order</th>
              <th scope="col">Variant</th>
              <th scope="col" className={tableStyles.num}>
                Duration
              </th>
              <th scope="col" className={tableStyles.num}>
                Queries
              </th>
            </tr>
          </thead>
          <tbody>
            {r.measurements.map((m) => (
              <tr key={m.sequenceNo}>
                <td className={tableStyles.num}>{m.sequenceNo}</td>
                <td>{m.variant === 'BEFORE' ? 'Before' : 'After'}</td>
                <td className={tableStyles.num}>{formatDuration(m.durationMs)}</td>
                <td className={tableStyles.num}>{m.statementCount}</td>
              </tr>
            ))}
          </tbody>
        </Table>
      </details>
    </>
  );
}

/** "Copy 17.12, tested on 18.0"; one version when both are the same or only one is known. */
function versions(copy: string | null | undefined, server: string | null | undefined): string {
  if (copy && server && copy !== server) return `Copy ${copy}, tested on ${server}`;
  return server ?? copy ?? 'Not recorded';
}

function Conditions({ result: r }: { result: VerificationResult }) {
  const c = r.conditions;
  return (
    <dl className={styles.conditions}>
      <dt>Database copy</dt>
      <dd>{r.snapshotName}</dd>
      <dt>Workload</dt>
      {/* null for results before the period was stored (ADR 0086) */}
      <dd>{r.workload ?? 'Recorded executions of the query'}</dd>
      <dt>Runs</dt>
      <dd>
        {r.verification.repetitions} + {r.verification.repetitions}
      </dd>
      <dt>Requests per run</dt>
      <dd>{formatCount(c.requestsPerRun)}</dd>
      <dt>Warm-up runs per variant</dt>
      <dd>{c.warmupRuns}</dd>
      <dt>CPU limit</dt>
      <dd>{c.cpuLimit} cores</dd>
      <dt>Memory limit</dt>
      <dd>{c.memoryLimitMb} MB</dd>
      <dt>Added network delay</dt>
      <dd>{c.latencyMs} ms per statement</dd>
      <dt>Seeds (order, values)</dt>
      <dd>
        {c.orderSeed}, {c.synthesisSeed}
      </dd>
      <dt>PostgreSQL</dt>
      <dd>{versions(c.copyVersion, c.serverVersion)}</dd>
      <dt>Empty query</dt>
      <dd>{c.emptyQueryMs == null ? 'Not recorded' : formatMs(c.emptyQueryMs)}</dd>
      <dt>PostgreSQL image</dt>
      <dd className={styles.digest}>{c.imageDigest ?? 'Not recorded'}</dd>
    </dl>
  );
}

/** SCR-09 body in one column (ADR 0069): the fix, the answer, the decision, then the evidence on demand. */
export function VerificationResultView({
  result: r,
  projectId,
}: {
  result: VerificationResult;
  projectId: number;
}) {
  const merged = r.suggestion.mergedIntoId;
  return (
    <div className={styles.page}>
      <CodeLine code={r.suggestion.change} copyLabel="Copy the fix" />
      <ResultHero result={r} />
      {merged ? (
        <Banner tone="info">
          {I.I12} <Link to={paths.verify(projectId, merged)}>Open the current suggestion</Link>
        </Banner>
      ) : (
        <NextStep result={r} projectId={projectId} />
      )}
      {r.conditions.notes.length > 0 ? (
        <Banner tone="warning">
          <ul className={styles.notes}>
            {r.conditions.notes.map((note) => (
              <li key={note}>{note}</li>
            ))}
          </ul>
        </Banner>
      ) : null}
      <EvidenceSections
        sections={[
          { id: 'numbers', title: 'Numbers', content: <Numbers result={r} /> },
          { id: 'plans', title: 'What changed', content: <WholeRequest result={r} /> },
          { id: 'conditions', title: 'Conditions', content: <Conditions result={r} /> },
          {
            id: 'history',
            title: 'History',
            content: <DecisionHistory history={r.suggestion.history} />,
          },
        ]}
      />
    </div>
  );
}

/** The same pair as on the problem (ADR 0107): the test is evidence, the plan is the decision. */
function NextStep({ result: r, projectId }: { result: VerificationResult; projectId: number }) {
  const { suggestion: s, verdict } = r;
  const user = useCurrentUser();
  const mayPlan = can(user, 'verify');
  const problem = useProblem(s.problemId).data;
  const plan = useFixPlan(projectId).data;
  const add = usePlanFix(projectId);
  if (!problem || !plan) return null;
  const reject = <WontFixButton problem={problem} projectId={projectId} />;
  const runs = verdict === 'INCONCLUSIVE' ? runsForVerdict(r, r.verification.repetitions) : null;
  const testAgain = (variant: 'primary' | 'secondary') =>
    verdict === 'INCONCLUSIVE' && mayPlan ? (
      <ButtonLink to={`${paths.verify(projectId, s.id)}${runs ? `?runs=${runs}` : ''}`} variant={variant}>
        {runs ? `Test again with ${runs} runs` : 'Test again'}
      </ButtonLink>
    ) : null;
  if (plannedFor(plan.fixes, s.problemId)?.suggestion?.id === s.id)
    return (
      <div className={styles.planOrReject}>
        <ButtonLink to={paths.fixPlan(projectId)} variant="primary">
          Open Fix plan
        </ButtonLink>
        {testAgain('secondary')}
      </div>
    );
  if (problem.status !== 'OPEN' || plan.fixes.some((f) => f.step === 'DONE' && f.suggestion?.id === s.id))
    return (
      <div className={styles.planOrReject}>
        <ButtonLink to={paths.problem(projectId, s.problemId)}>Open the problem</ButtonLink>
      </div>
    );
  if (verdict === 'IMPROVES')
    return (
      <div className={styles.planOrReject}>
        {mayPlan ? (
          <Button
            variant="success"
            icon="list-checks"
            loading={add.isPending}
            onClick={() => add.mutate({ problemId: s.problemId, suggestion: s })}
          >
            Add to plan
          </Button>
        ) : null}
        {reject}
      </div>
    );
  return (
    <div className={styles.planOrReject}>
      {verdict !== 'INCONCLUSIVE' ? (
        <ButtonLink to={paths.problem(projectId, s.problemId)} variant="primary">
          Choose another fix
        </ButtonLink>
      ) : (
        testAgain('primary')
      )}
      {reject}
      {verdict === 'INCONCLUSIVE' && !runs ? (
        <InfoTip>More runs will hardly change this. Use a less busy machine or longer runs.</InfoTip>
      ) : null}
    </div>
  );
}
