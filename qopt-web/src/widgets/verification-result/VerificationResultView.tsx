import { Link } from 'react-router';
import { verdictSentence, verdicts } from '@/entities/suggestion';
import { DecisionPanel } from '@/features/decide-suggestion';
import type { VerificationResult } from '@/shared/api';
import { I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';
import { formatMs, formatQueries, formatSpeedup } from '@/shared/lib/format';
import { Banner, ButtonLink, Icon, Table, tableStyles } from '@/shared/ui';
import { CertaintyChart } from './CertaintyChart';
import { PlanComparison } from './PlanComparison';
import { RunsChart } from './RunsChart';
import styles from './VerificationResult.module.css';

function Expandable({ title, meta, children }: { title: string; meta: string; children: React.ReactNode }) {
  return (
    <details>
      <summary>
        {title}
        <span className={styles.summaryMeta}>{meta}</span>
        <Icon name="chevron-down" />
      </summary>
      {children}
    </details>
  );
}

/** One number of the summary strip, with the value before the change when there is one. */
function Tile({ label, value, before }: { label: string; value: string; before?: string }) {
  return (
    <div className={styles.tile}>
      <dt>{label}</dt>
      <dd>
        <span className={styles.tileValue}>{value}</span>
        {before ? <span className={styles.tileBefore}>from {before}</span> : null}
      </dd>
    </div>
  );
}

/**
 * SCR-09 body: the verdict and its numbers in one strip on top, then the charts and the collapsed evidence on the
 * left and the decision on the right (D19).
 */
export function VerificationResultView({
  result: r,
  projectId,
}: {
  result: VerificationResult;
  projectId: number;
}) {
  // Speedup = inverse of the ratio of geometric means: the value the 95% range and the verdict refer to, and the
  // speedup the suggestion list shows. The ratio of medians can differ (E2E-7 of the PetClinic test: 7.9x vs 7.6x).
  const speedup = 1 / r.ratio;
  const v = verdicts[r.verdict];
  return (
    <div className={styles.page}>
      <section className={styles.overview} aria-label="Summary">
        <div className={cx(styles.verdictBox, styles[v.tone])}>
          <p className={styles.verdictTitle}>
            <Icon name={v.icon} size={20} />
            {v.label}
          </p>
          <p>{verdictSentence(r.verdict, r.baselineCv, r.cvLimit)}</p>
          {r.verdict === 'IMPROVES' ? null : <p>{v.next}</p>}
        </div>
        <dl className={styles.tiles}>
          <Tile label="Speedup (geometric mean)" value={formatSpeedup(speedup)} />
          <Tile
            label="Typical duration (median)"
            value={formatMs(r.after.medianMs)}
            before={formatMs(r.before.medianMs)}
          />
          <Tile
            label="Worst case (95th percentile)"
            value={formatMs(r.after.p95Ms)}
            before={formatMs(r.before.p95Ms)}
          />
          <Tile
            label="Queries per request"
            value={formatQueries(r.after.queriesPerRequest)}
            before={formatQueries(r.before.queriesPerRequest)}
          />
        </dl>
      </section>
      <div className={styles.layout}>
        <div className={styles.evidence}>
          <RunsChart
            measurements={r.measurements}
            medianBefore={r.before.medianMs}
            medianAfter={r.after.medianMs}
          />
          <CertaintyChart
            ratio={r.ratio}
            ciLower={r.ciLower}
            ciUpper={r.ciUpper}
            neutralLower={r.neutralLower}
            neutralUpper={r.neutralUpper}
            runs={r.verification.repetitions}
            baselineCv={r.baselineCv}
            cvLimit={r.cvLimit}
          />
          <div className={styles.detailsCard}>
            <Expandable title="Measured runs" meta={`${r.measurements.length} values in ms`}>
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
            </Expandable>
            <Expandable
              title="Execution plans before and after"
              meta={
                r.plans.length === 1 ? 'One statement, as trees' : `${r.plans.length} statements, as trees`
              }
            >
              <PlanComparison pairs={r.plans} />
            </Expandable>
            <Expandable title="Conditions of the run" meta="Copy, seeds, CPU, memory, image">
              <dl className={styles.conditions}>
                <dt>Database copy</dt>
                <dd>{r.snapshotName}</dd>
                <dt>Workload</dt>
                <dd>{r.workload ?? 'Recorded requests of the query'}</dd>
                <dt>Warm-up runs per variant</dt>
                <dd>{r.conditions.warmupRuns}</dd>
                <dt>CPU limit</dt>
                <dd>{r.conditions.cpuLimit} cores</dd>
                <dt>Memory limit</dt>
                <dd>{r.conditions.memoryLimitMb} MB</dd>
                <dt>Added network delay</dt>
                <dd>{r.conditions.latencyMs} ms per statement</dd>
                <dt>Seeds (order, values)</dt>
                <dd>
                  {r.conditions.orderSeed}, {r.conditions.synthesisSeed}
                </dd>
                <dt>PostgreSQL image</dt>
                <dd className={styles.digest}>{r.conditions.imageDigest ?? 'Not recorded'}</dd>
              </dl>
            </Expandable>
          </div>
        </div>
        <aside className={styles.summary} aria-label="Decision and next steps">
          {r.verdict === 'INCONCLUSIVE' && !r.suggestion.mergedIntoId ? (
            <ButtonLink to={paths.verify(projectId, r.suggestion.id)} variant="secondary">
              Verify again with more runs
            </ButtonLink>
          ) : null}
          {r.suggestion.mergedIntoId ? (
            <Banner tone="info">
              {I.I12}{' '}
              <Link to={paths.verify(projectId, r.suggestion.mergedIntoId)}>Open the current suggestion</Link>
            </Banner>
          ) : (
            <DecisionPanel suggestion={r.suggestion} verdict={r.verdict} />
          )}
          <p className={styles.safety}>
            <Icon name="shield-check" />
            The production database was not touched.
          </p>
        </aside>
      </div>
    </div>
  );
}
