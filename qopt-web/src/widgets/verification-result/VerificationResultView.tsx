import { Link } from 'react-router';
import { DecisionHistory, DecisionPanel } from '@/features/decide-suggestion';
import type { VerificationResult } from '@/shared/api';
import { I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatMs, formatQueries, formatShare } from '@/shared/lib/format';
import { Banner, ButtonLink, CodeLine, Icon, Table, tableStyles } from '@/shared/ui';
import { EvidenceSections } from './EvidenceSections';
import { PlanComparison } from './PlanComparison';
import { ResultHero } from './ResultHero';
import styles from './VerificationResult.module.css';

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
          label="Typical (median)"
          value={formatMs(r.after.medianMs)}
          note={`was ${formatMs(r.before.medianMs)}`}
        />
        <Fact
          label="Worst case (95th percentile)"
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
          note={
            r.baselineCv > r.cvLimit && r.verdict !== 'INCONCLUSIVE'
              ? 'high, but the effect is clear'
              : `limit ${formatShare(r.cvLimit)}`
          }
        />
      </dl>
      <details className={styles.runs}>
        <summary>
          Measured runs
          <span className={styles.factNote}>{r.measurements.length}</span>
          <Icon name="chevron-down" />
        </summary>
        <Table caption="Measured runs in the order they ran, in milliseconds">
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
                <td className={tableStyles.num}>{m.durationMs.toFixed(2)}</td>
                <td className={tableStyles.num}>{m.statementCount}</td>
              </tr>
            ))}
          </tbody>
        </Table>
      </details>
    </>
  );
}

function Conditions({ result: r }: { result: VerificationResult }) {
  const c = r.conditions;
  return (
    <dl className={styles.conditions}>
      <dt>Database copy</dt>
      <dd>{r.snapshotName}</dd>
      <dt>Workload</dt>
      {/* The API does not store the chosen workload (always null); the replay uses the recorded requests. */}
      <dd>{r.workload ?? 'Recorded requests of the query'}</dd>
      <dt>Runs</dt>
      <dd>
        {r.verification.repetitions} + {r.verification.repetitions}
      </dd>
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
        <DecisionPanel
          suggestion={r.suggestion}
          verdict={r.verdict}
          baselineCv={r.baselineCv}
          cvLimit={r.cvLimit}
          action={
            r.verdict === 'INCONCLUSIVE' ? (
              <ButtonLink to={paths.verify(projectId, r.suggestion.id)} variant="primary">
                Verify again with more runs
              </ButtonLink>
            ) : null
          }
        />
      )}
      <EvidenceSections
        sections={[
          { id: 'numbers', title: 'Numbers', content: <Numbers result={r} /> },
          { id: 'plans', title: 'Plans', content: <PlanComparison pairs={r.plans} /> },
          { id: 'conditions', title: 'Conditions', content: <Conditions result={r} /> },
          {
            id: 'history',
            title: 'History',
            content: <DecisionHistory history={r.suggestion.history} />,
          },
        ]}
      />
      <p className={styles.safety}>
        <Icon name="shield-check" />
        Tested on a copy. The production database was not touched.
      </p>
    </div>
  );
}
