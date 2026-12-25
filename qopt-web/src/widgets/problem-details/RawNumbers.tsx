import type { ProblemDetail } from '@/shared/api';
import { formatCount, formatMs, formatShare } from '@/shared/lib/format';
import { CodeBlock, Icon } from '@/shared/ui';
import { requestsMeasured, timePerRequest } from './model';
import styles from './ProblemDetails.module.css';

/** Facts the panel already shows as text, as a picture or as rows of their own. */
const SHOWN = /^(advice|no_suggestion_reason|top_\d+|requests|affected_requests)$/;

/** Checks of a setting or of the schema: no query causes them, so none is shown (issue 18 of the system test). */
const WITHOUT_QUERY: ProblemDetail['type'][] = ['OPEN_SESSION_IN_VIEW', 'DUPLICATE_INDEX'];

/** "SQL and raw numbers": everything measured, closed until someone needs it (ADR 0081). */
export function RawNumbers({ problem: p }: { problem: ProblemDetail }) {
  const requests = requestsMeasured(p);
  const perRequest = timePerRequest(p);
  const hasQuery = !WITHOUT_QUERY.includes(p.type);
  const rows: [string, string][] = [
    ...(requests === null ? [] : [['Requests measured', formatCount(requests)] as [string, string]]),
    ...(hasQuery
      ? [
          [p.type === 'CHATTY_REQUEST' ? 'Queries in total' : 'Runs in total', formatCount(p.calls)] as [
            string,
            string,
          ],
        ]
      : []),
    ...(perRequest === null
      ? []
      : [['Average database time per request', formatMs(perRequest)] as [string, string]]),
    ...(p.type === 'CHATTY_REQUEST' || !hasQuery
      ? []
      : [
          [
            'Share of database time',
            p.shareOfTime === null ? 'Not measured' : formatShare(p.shareOfTime),
          ] as [string, string],
        ]),
    ...(p.fullScan
      ? [
          ['Rows in the table', formatCount(p.fullScan.tableRows)] as [string, string],
          ['Rows found (estimate)', formatCount(p.fullScan.planRows)] as [string, string],
        ]
      : []),
    ...p.facts
      .filter((f) => !SHOWN.test(f.name))
      .map((f): [string, string] => [f.label, f.unit ? `${f.value} ${f.unit}` : f.value]),
  ];
  return (
    <details className={styles.raw}>
      <summary>
        <Icon name="chevron-right" />
        {hasQuery ? 'SQL and raw numbers' : 'Raw numbers'}
      </summary>
      <div className={styles.rawBody}>
        {hasQuery && p.type !== 'CHATTY_REQUEST' ? (
          <CodeBlock
            label={p.nPlusOne ? 'Repeated query' : 'Query'}
            className={styles.sql}
            code={p.query}
            highlight
            hideLabel
          />
        ) : null}
        <dl className={styles.rawRows}>
          {rows.map(([label, value]) => (
            <div key={label}>
              <dt>{label}</dt>
              <dd>{value}</dd>
            </div>
          ))}
        </dl>
        {p.fullScan?.plan ? <CodeBlock label="Execution plan" code={p.fullScan.plan} /> : null}
      </div>
    </details>
  );
}
