import { useEffect, useMemo } from 'react';
import { Link } from 'react-router';
import { effect, fixedRows, foundAgain, shortTitle, useFixPlan, type FixedRow } from '@/entities/fix-plan';
import { ProblemTypeChip, useProblems } from '@/entities/problem';
import { useProjectId } from '@/entities/project';
import { paths } from '@/shared/config/routes';
import { formatDate } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  ButtonLink,
  Chip,
  EmptyState,
  InlineError,
  PageHeader,
  SkeletonRows,
  Table,
  tableStyles,
} from '@/shared/ui';
import styles from './FixedPage.module.css';

/** SCR-22 Fixed: what helped, by how much, when, and who changed the code (ADR 0107, ADR 0110). */
export function FixedPage() {
  const projectId = useProjectId();
  const plan = useFixPlan(projectId);
  const problems = useProblems(projectId, '24h');
  const pending = plan.isPending || problems.isPending;
  const skeleton = useDelayedFlag(pending);
  const failed = [plan, problems].find((q) => q.isError && !q.data);
  const rows = useMemo(
    () => fixedRows(plan.data?.fixes, problems.data?.items ?? []),
    [plan.data, problems.data],
  );
  useEffect(() => {
    document.title = 'Fixed - Query Optimizer';
  }, []);
  return (
    <>
      <PageHeader title="Fixed" info="Fixes that new requests of your application show to work." />
      {failed ? (
        <InlineError
          noun="fixed problems"
          onRetry={() => void failed.refetch()}
          retrying={failed.isFetching}
        />
      ) : pending ? (
        skeleton ? (
          <SkeletonRows label="Loading fixed problems" />
        ) : null
      ) : rows.length === 0 ? (
        <EmptyState
          message="Nothing fixed yet. A fix comes here when it works in your running application."
          action={
            <ButtonLink to={paths.fixPlan(projectId)} variant="primary">
              Open Fix plan
            </ButtonLink>
          }
        />
      ) : (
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
            {rows.map((row) => (
              <Row key={row.fix ? `fix-${row.fix.id}` : `problem-${row.problem?.id}`} {...row} />
            ))}
          </tbody>
        </Table>
      )}
    </>
  );
}

function Row({ fix, problem: p, at }: FixedRow) {
  const projectId = useProjectId();
  const numbers = fix && effect(fix);
  const id = p?.id ?? fix?.problemId;
  const merged = fix?.mergedPullRequest;
  return (
    <tr className={fix ? undefined : styles.gone}>
      <td>
        <span className={styles.title}>
          {p ? <ProblemTypeChip type={p.type} /> : null}
          <Link
            className={tableStyles.rowLink}
            to={`${paths.problem(projectId, id ?? 0)}?status=NOT_DETECTED&view=full`}
          >
            {p?.title ?? fix?.problemTitle}
          </Link>
          {fix && p && foundAgain(fix, p) ? (
            <Chip tone="warning" icon="triangle-alert" label="Found again" />
          ) : null}
        </span>
        <span className={tableStyles.code}>{p?.endpoint ?? fix?.endpoint}</span>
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
            {fix.suggestion ? shortTitle(fix.title) : merged ? null : 'Changed by hand'}
            {merged ? (
              <a href={merged.url} target="_blank" rel="noreferrer">
                Pull request #{merged.number}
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
}
