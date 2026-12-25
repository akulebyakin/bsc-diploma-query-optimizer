import type { ProblemDetail } from '@/shared/api';
import { formatDateTime } from '@/shared/lib/format';
import { Chip, InfoTip, Table, tableStyles, type ChipTone, type IconName } from '@/shared/ui';
import styles from './ProblemDetails.module.css';

type Trace = NonNullable<ProblemDetail['trace']>;
type Measure = Trace['before'];

const CHANGE: Record<NonNullable<Trace['change']>, { label: string; tone: ChipTone; icon: IconName }> = {
  FEWER: { label: 'Fewer runs', tone: 'success', icon: 'arrow-down' },
  SAME: { label: 'No change', tone: 'neutral', icon: 'equal' },
  MORE: { label: 'More runs', tone: 'neutral', icon: 'arrow-up' },
};

const perRequest = (n: number) => (n >= 10 ? n.toFixed(0) : n.toFixed(1));

function Row({ name, m }: { name: string; m: Measure }) {
  return (
    <tr>
      <th scope="row">
        {name}
        <span className={styles.when}>{formatDateTime(m.measuredAt)}</span>
      </th>
      <td className={tableStyles.num}>{m.requests}</td>
      <td className={tableStyles.num}>{perRequest(m.executionsPerRequest)}</td>
      <td className={tableStyles.num}>{perRequest(m.statementsPerRequest)}</td>
      <td className={tableStyles.num}>{m.maxBatchSize}</td>
    </tr>
  );
}

/** Method T (ADR 0065): the endpoint's trace when the problem was found and in the newest later analysis. */
export function TraceCompare({ trace, headingLevel }: { trace: Trace; headingLevel: 2 | 3 }) {
  const Heading = headingLevel === 2 ? 'h2' : 'h3';
  const change = trace.change ? CHANGE[trace.change] : null;
  return (
    <section className={styles.trace} aria-label="First and latest analysis">
      <div className={styles.traceHead}>
        <Heading className={styles.traceTitle}>First / latest analysis</Heading>
        <InfoTip>
          Measured by the analysis on this endpoint: first when the problem was found, then in the newest
          later analysis. The traffic may differ, so a change does not prove a fix. Runs = executions of this
          query; a JDBC batch counts once.
        </InfoTip>
        {change ? <Chip label={change.label} tone={change.tone} icon={change.icon} /> : null}
      </div>
      <Table caption="First and latest analysis">
        <thead>
          <tr>
            <th scope="col">Analysis</th>
            <th scope="col" className={tableStyles.num}>
              Requests
            </th>
            <th scope="col" className={tableStyles.num}>
              Runs / request
            </th>
            <th scope="col" className={tableStyles.num}>
              Queries / request
            </th>
            <th scope="col" className={tableStyles.num}>
              Max batch
            </th>
          </tr>
        </thead>
        <tbody>
          <Row name="First found" m={trace.before} />
          {trace.after ? <Row name="Latest" m={trace.after} /> : null}
        </tbody>
      </Table>
    </section>
  );
}
