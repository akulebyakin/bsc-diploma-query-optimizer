import { useMemo } from 'react';
import { Link, useNavigate } from 'react-router';
import { useProjectId } from '@/entities/project';
import { VerdictChip, verdicts } from '@/entities/suggestion';
import { useVerifications, VerificationStatusChip } from '@/entities/verification';
import type { VerificationSummary } from '@/shared/api';
import { E } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatDate } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  ButtonLink,
  EmptyState,
  InlineError,
  PageHeader,
  SkeletonRows,
  Dumbbell,
  Table,
  tableStyles,
  toneColor,
} from '@/shared/ui';
import styles from './VerificationsPage.module.css';

/** Top of the duration scale: the slowest "before", rounded up to a multiple of 4 ms (16 ms for 14.2 ms). */
function scaleOf(list: VerificationSummary[]): number {
  const max = Math.max(0, ...list.map((v) => Math.max(v.beforeMedianMs ?? 0, v.afterMedianMs ?? 0)));
  return Math.max(4, Math.ceil(max / 4) * 4);
}

const ms = (v: number) => v.toFixed(1);

/** SCR-11 Verifications: running rows open SCR-08, finished rows SCR-09. */
export function VerificationsPage() {
  const projectId = useProjectId();
  const navigate = useNavigate();
  const list = useVerifications(projectId);
  const skeleton = useDelayedFlag(list.isPending);
  const scale = useMemo(() => scaleOf(list.data ?? []), [list.data]);

  return (
    <>
      <PageHeader
        title="All tests"
        breadcrumbs={[{ label: 'Fix plan', to: paths.fixPlan(projectId) }, { label: 'All tests' }]}
        info="Every test of a fix on a copy of the database, newest first."
        actions={
          <ButtonLink to={paths.report(projectId)} icon="file-chart-column">
            Project report
          </ButtonLink>
        }
      />
      {list.isError ? (
        <InlineError noun="verifications" onRetry={() => void list.refetch()} retrying={list.isFetching} />
      ) : list.isPending ? (
        skeleton ? (
          <SkeletonRows label="Loading verifications" />
        ) : null
      ) : list.data.length === 0 ? (
        <EmptyState
          message={E.E07}
          action={
            <ButtonLink to={paths.problems(projectId)} variant="primary">
              Open problems
            </ButtonLink>
          }
        />
      ) : (
        <Table caption="All tests" stack>
          <thead className={styles.head}>
            <tr>
              <th scope="col">Fix</th>
              <th scope="col">Result</th>
              <th scope="col" className={styles.durationCol}>
                <span className={styles.durationHead}>
                  Median time
                  <span className={styles.legend} aria-hidden="true">
                    <span>
                      <span className={styles.dot} style={{ background: 'var(--color-chart-before)' }} />
                      before
                    </span>
                    <span>
                      <span className={styles.dot} style={{ background: 'var(--color-success-strong)' }} />
                      after
                    </span>
                  </span>
                </span>
              </th>
              <th scope="col" className={tableStyles.num}>
                Gain
              </th>
              <th scope="col" className={tableStyles.num}>
                Started
              </th>
            </tr>
          </thead>
          <tbody>
            {list.data.map((v) => {
              const href = paths.verification(projectId, v.id);
              return (
                <tr key={v.id} className={tableStyles.clickable} onClick={() => void navigate(href)}>
                  <td>
                    <Link className={tableStyles.rowLink} to={href} onClick={(e) => e.stopPropagation()}>
                      {v.suggestionTitle}
                    </Link>
                  </td>
                  <td data-label="Verdict">
                    {v.verdict ? (
                      <VerdictChip verdict={v.verdict} />
                    ) : (
                      <VerificationStatusChip status={v.status} />
                    )}
                  </td>
                  <td className={styles.durationCol} data-label="Typical duration">
                    {v.beforeMedianMs != null && v.afterMedianMs != null && v.verdict ? (
                      <span className={styles.duration}>
                        <Dumbbell
                          before={v.beforeMedianMs}
                          after={v.afterMedianMs}
                          max={scale}
                          color={toneColor(verdicts[v.verdict].tone)}
                          label={`Typical duration ${ms(v.beforeMedianMs)} ms before, ${ms(v.afterMedianMs)} ms after`}
                        />
                        <span className={styles.durationText} aria-hidden="true">
                          {`${ms(v.beforeMedianMs)} → ${ms(v.afterMedianMs)} ms`}
                        </span>
                      </span>
                    ) : v.status === 'FAILED' || v.status === 'REFUSED' ? (
                      <Link className={styles.why} to={href} onClick={(e) => e.stopPropagation()}>
                        Why it failed
                      </Link>
                    ) : null}
                  </td>
                  <td
                    className={`${tableStyles.num} ${styles.speedup}`}
                    data-label="Speedup"
                    style={v.verdict ? { color: `var(--color-${verdicts[v.verdict].tone}-text)` } : undefined}
                  >
                    {v.speedup != null ? `${v.speedup.toFixed(1)}×` : '–'}
                  </td>
                  <td className={`${tableStyles.num} ${styles.requested}`} data-label="Requested">
                    {[v.requestedBy, formatDate(v.requestedAt)].filter(Boolean).join(' · ')}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </Table>
      )}
      {list.data?.some((v) => v.beforeMedianMs != null) ? (
        <p className={styles.scale} aria-hidden="true">{`scale 0–${scale} ms`}</p>
      ) : null}
    </>
  );
}
