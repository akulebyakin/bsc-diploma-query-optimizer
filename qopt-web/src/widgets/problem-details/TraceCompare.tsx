import type { ProblemDetail } from '@/shared/api';
import { formatDateTime } from '@/shared/lib/format';
import { Chip, Table, tableStyles, type ChipTone, type IconName } from '@/shared/ui';
import { More } from './More';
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
export function TraceCompare({ trace }: { trace: Trace }) {
  const change = trace.change ? CHANGE[trace.change] : null;
  return (
    <More
      title="First / latest analysis"
      brief={
        !change ? null : trace.change === 'SAME' ? (
          change.label
        ) : (
          <Chip label={change.label} tone={change.tone} icon={change.icon} />
        )
      }
    >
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
    </More>
  );
}
