import { Link } from 'react-router';
import { effect, fixedBy } from '@/entities/fix-plan';
import { ProblemTypeChip } from '@/entities/problem';
import type { PlannedFix, ProblemSummary } from '@/shared/api';
import { formatDate } from '@/shared/lib/format';
import { Table, tableStyles } from '@/shared/ui';
import styles from './FixedList.module.css';

/** The "Fixed" tab: what helped, by how much, when, and who changed the code (ADR 0107). */
export function FixedList({
  items,
  fixes,
  hrefFor,
}: {
  items: ProblemSummary[];
  fixes: readonly PlannedFix[];
  hrefFor: (id: number) => string;
}) {
  const rows = items
    .map((problem) => {
      const fix = fixedBy(fixes, problem);
      return { problem, fix, at: fix?.fixedAt ?? fix?.codeChangedAt ?? problem.lastDetectedAt };
    })
    .sort((a, b) => Number(!a.fix) - Number(!b.fix) || b.at.localeCompare(a.at));
  return (
    <Table caption="Fixed problems, newest first" stack>
      <thead>
        <tr>
          <th scope="col">Problem</th>
          <th scope="col">Before and after</th>
          <th scope="col">Fixed by</th>
          <th scope="col">Date</th>
        </tr>
      </thead>
      <tbody>
        {rows.map(({ problem: p, fix, at }) => {
          const numbers = fix && effect(fix);
          return (
            <tr key={p.id} className={fix ? undefined : styles.gone}>
              <td>
                <span className={styles.title}>
                  <ProblemTypeChip type={p.type} />
                  <Link className={tableStyles.rowLink} to={hrefFor(p.id)}>
                    {p.title}
                  </Link>
                </span>
                <span className={tableStyles.code}>{p.endpoint}</span>
              </td>
              <td data-label="Before and after">
                {numbers?.after != null ? (
                  <span className={styles.change}>
                    <s>{numbers.before}</s> <span aria-hidden="true">→</span> <b>{numbers.after}</b>
                    <small>{numbers.unit}</small>
                  </span>
                ) : fix ? (
                  'Works live'
                ) : (
                  'No longer found'
                )}
              </td>
              <td data-label="Fixed by">
                {fix ? (
                  <span className={styles.by}>
                    {fix.title}
                    {fix.mergedPullRequest ? (
                      <a href={fix.mergedPullRequest.url} target="_blank" rel="noreferrer">
                        Pull request #{fix.mergedPullRequest.number}
                      </a>
                    ) : fix.codeChangedBy ? (
                      <small>{fix.codeChangedBy}</small>
                    ) : null}
                  </span>
                ) : (
                  'Not from the Fix plan'
                )}
              </td>
              <td data-label="Date">{formatDate(at)}</td>
            </tr>
          );
        })}
      </tbody>
    </Table>
  );
}
