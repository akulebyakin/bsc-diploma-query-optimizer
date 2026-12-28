import { Link } from 'react-router';
import { ProblemTypeChip, useClearWontFix } from '@/entities/problem';
import { can, useCurrentUser } from '@/entities/session';
import { errorText } from '@/features/wont-fix';
import type { ProblemSummary } from '@/shared/api';
import { formatDate } from '@/shared/lib/format';
import { Button, Table, tableStyles, toast } from '@/shared/ui';
import styles from './RejectedList.module.css';

/** The "Rejected" tab: the reason and, for a tech lead, the way back (ADR 0099). */
export function RejectedList({
  items,
  hrefFor,
}: {
  items: ProblemSummary[];
  hrefFor: (id: number) => string;
}) {
  const mayDecide = can(useCurrentUser(), 'decide');
  return (
    <Table caption="Rejected problems" stack>
      <thead>
        <tr>
          <th scope="col">Problem</th>
          <th scope="col">Reason</th>
          <th scope="col">Rejected by</th>
          {mayDecide ? <th scope="col">Action</th> : null}
        </tr>
      </thead>
      <tbody>
        {items.map((p) => (
          <RejectedRow key={p.id} problem={p} href={hrefFor(p.id)} mayDecide={mayDecide} />
        ))}
      </tbody>
    </Table>
  );
}

function RejectedRow({
  problem: p,
  href,
  mayDecide,
}: {
  problem: ProblemSummary;
  href: string;
  mayDecide: boolean;
}) {
  const why = p.wontFix;
  const clear = useClearWontFix(p.id);
  return (
    <tr>
      <td>
        <span className={styles.title}>
          <ProblemTypeChip type={p.type} />
          <Link className={tableStyles.rowLink} to={href}>
            {p.title}
          </Link>
        </span>
        <span className={tableStyles.code}>{p.endpoint}</span>
      </td>
      <td data-label="Reason">{why?.reason}</td>
      <td data-label="Rejected by">
        {why ? [why.markedBy, formatDate(why.markedAt)].filter(Boolean).join(', ') : null}
      </td>
      {mayDecide ? (
        <td data-label="Action">
          <Button
            loading={clear.isPending}
            onClick={() => clear.mutate(undefined, { onError: (e) => toast.error(errorText(e)) })}
          >
            Back to To do
          </Button>
        </td>
      ) : null}
    </tr>
  );
}
