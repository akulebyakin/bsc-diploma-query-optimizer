import { Link, useNavigate } from 'react-router';
import { useProjectId } from '@/entities/project';
import { VerdictChip } from '@/entities/suggestion';
import { useVerifications, VerificationStatusChip } from '@/entities/verification';
import { E } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatDateTime, formatElapsed } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  ButtonLink,
  EmptyState,
  InlineError,
  PageHeader,
  SkeletonRows,
  Table,
  tableStyles,
} from '@/shared/ui';

/** SCR-11 Verifications: running rows open SCR-08, finished rows SCR-09. */
export function VerificationsPage() {
  const projectId = useProjectId();
  const navigate = useNavigate();
  const list = useVerifications(projectId);
  const skeleton = useDelayedFlag(list.isPending);

  return (
    <>
      <PageHeader
        title="Verifications"
        subtitle="Replays of suggestions on a database copy, newest first."
        actions={<ButtonLink to={paths.report(projectId)}>Project report</ButtonLink>}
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
            <ButtonLink to={paths.suggestions(projectId)} variant="primary">
              Go to suggestions
            </ButtonLink>
          }
        />
      ) : (
        <Table caption="Verifications">
          <thead>
            <tr>
              <th scope="col">Suggestion</th>
              <th scope="col">Status</th>
              <th scope="col">Verdict</th>
              <th scope="col">Requested by</th>
              <th scope="col">Requested</th>
              <th scope="col" className={tableStyles.num}>
                Duration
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
                  <td>
                    <VerificationStatusChip status={v.status} />
                  </td>
                  <td>{v.verdict ? <VerdictChip verdict={v.verdict} /> : '-'}</td>
                  <td>{v.requestedBy ?? '-'}</td>
                  <td>{formatDateTime(v.requestedAt)}</td>
                  <td className={tableStyles.num}>
                    {v.durationSeconds != null ? formatElapsed(v.durationSeconds) : '-'}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </Table>
      )}
    </>
  );
}
