import { Link } from 'react-router';
import { ProblemTypeChip, useClearWontFix, useProblem } from '@/entities/problem';
import type { ProblemSummary } from '@/shared/api';
import { formatDate } from '@/shared/lib/format';
import { Button, Table, tableStyles } from '@/shared/ui';
import styles from './FixedList.module.css';

/** PROTOTYPE: the "Rejected" tab with the reason and the way back. The platform would send the reason with the list. */
export function RejectedList({ items, hrefFor }: { items: ProblemSummary[]; hrefFor: (id: number) => string }) {
  return (
    <Table caption="Rejected problems" stack>
      <thead>
        <tr>
          <th scope="col">Problem</th>
          <th scope="col">Reason</th>
          <th scope="col">Rejected by</th>
          <th scope="col">Action</th>
        </tr>
      </thead>
      <tbody>
        {items.map((p) => (
          <RejectedRow key={p.id} problem={p} href={hrefFor(p.id)} />
        ))}
      </tbody>
    </Table>
  );
}

function RejectedRow({ problem: p, href }: { problem: ProblemSummary; href: string }) {
  const why = useProblem(p.id).data?.wontFix;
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
        {why ? `${why.markedBy}, ${formatDate(why.markedAt)}` : null}
      </td>
      <td data-label="Action">
        <Button loading={clear.isPending} onClick={() => clear.mutate(undefined)}>
          Back to To do
        </Button>
      </td>
    </tr>
  );
}
