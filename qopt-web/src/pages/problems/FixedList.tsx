import { Link } from 'react-router';
import { ProblemTypeChip } from '@/entities/problem';
import type { ProblemSummary } from '@/shared/api';
import { formatDate } from '@/shared/lib/format';
import { Table, tableStyles } from '@/shared/ui';
import styles from './FixedList.module.css';

/** PROTOTYPE: the platform would send this with the problem once its fix works live. */
interface Fixed {
  before: string;
  after: string;
  unit: string;
  fix: string;
  /** Pull request number; null when the code was changed by hand. */
  pr: number | null;
  at: string;
}

const fixedById = () =>
  JSON.parse(localStorage.getItem('mockup.fixed') ?? '{}') as Record<number, Fixed | undefined>;

/** The "Fixed" tab: what helped, by how much, when and in which pull request. */
export function FixedList({ items, hrefFor }: { items: ProblemSummary[]; hrefFor: (id: number) => string }) {
  const fixed = fixedById();
  const when = (p: ProblemSummary) => fixed[p.id]?.at ?? p.lastDetectedAt;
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
        {[...items]
          .sort((a, b) => Number(!fixed[a.id]) - Number(!fixed[b.id]) || when(b).localeCompare(when(a)))
          .map((p) => {
            const f = fixed[p.id];
            return (
              <tr key={p.id} className={f ? undefined : styles.gone}>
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
                  {f ? (
                    <span className={styles.change}>
                      <s>{f.before}</s> <span aria-hidden="true">→</span> <b>{f.after}</b>
                      <small>{f.unit}</small>
                    </span>
                  ) : (
                    'No longer found'
                  )}
                </td>
                <td data-label="Fixed by">
                  {f ? (
                    <span className={styles.by}>
                      {f.fix}
                      {f.pr ? (
                        <a href={`https://github.com/x/pull/${f.pr}`} target="_blank" rel="noreferrer">
                          Pull request #{f.pr}
                        </a>
                      ) : (
                        <small>Changed by hand</small>
                      )}
                    </span>
                  ) : (
                    'Not from the Fix plan'
                  )}
                </td>
                <td data-label="Date">{formatDate(when(p))}</td>
              </tr>
            );
          })}
      </tbody>
    </Table>
  );
}
