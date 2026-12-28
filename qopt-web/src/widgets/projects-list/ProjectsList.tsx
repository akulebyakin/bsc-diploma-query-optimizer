import { useState, type ReactNode } from 'react';
import { Link, useNavigate } from 'react-router';
import { ConnectionBadge, useProjects } from '@/entities/project';
import { RegisterProjectDialog } from '@/features/register-project';
import { E } from '@/shared/config/messages';
import type { ProjectSummary } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { formatAgo, formatCount } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  Button,
  ButtonLink,
  EmptyState,
  InlineError,
  PageHeader,
  SkeletonRows,
  Table,
  tableStyles,
} from '@/shared/ui';

/** SCR-02 Projects: connected applications and "Register project" (SC1.2, ADR 0073). */
export function ProjectsList({ title, tabs }: { title: string; tabs?: ReactNode }) {
  const navigate = useNavigate();
  const projects = useProjects();
  const [registering, setRegistering] = useState(false);
  const showSkeleton = useDelayedFlag(projects.isPending);
  const registerButton = (
    <Button variant="primary" icon="plus" onClick={() => setRegistering(true)}>
      Register project
    </Button>
  );

  return (
    <>
      <PageHeader title={title} info="Your projects and those you were added to." actions={registerButton} />
      {tabs}
      {projects.isError ? (
        <InlineError noun="projects" onRetry={() => void projects.refetch()} retrying={projects.isFetching} />
      ) : projects.isPending ? (
        showSkeleton ? (
          <SkeletonRows rows={3} label="Loading projects" />
        ) : null
      ) : projects.data.length === 0 ? (
        <EmptyState message={E.E01} action={registerButton} />
      ) : (
        <Table caption="Projects" stack>
          <thead>
            <tr>
              <th scope="col">Name</th>
              <th scope="col">Application</th>
              <th scope="col" className={tableStyles.num}>
                Open problems
              </th>
              <th scope="col">Next</th>
            </tr>
          </thead>
          <tbody>
            {projects.data.map((p) => (
              <tr
                key={p.id}
                className={tableStyles.clickable}
                onClick={() => void navigate(paths.problems(p.id))}
              >
                <td>
                  <Link
                    className={tableStyles.rowLink}
                    to={paths.problems(p.id)}
                    onClick={(e) => e.stopPropagation()}
                  >
                    {p.name}
                  </Link>
                </td>
                <td>
                  <ConnectionBadge state={p.connection} />
                  {p.connection === 'SILENT' && p.lastDataAt ? (
                    <span className={undefined}>{`, last data ${formatAgo(p.lastDataAt)}`}</span>
                  ) : null}
                </td>
                <td className={tableStyles.num} data-label="Open problems">
                  {formatCount(p.openProblems)}
                </td>
                <td data-label="Next" onClick={(e) => e.stopPropagation()}>
                  <Next project={p} />
                </td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
      <RegisterProjectDialog open={registering} onClose={() => setRegistering(false)} />
    </>
  );
}

/** PROTOTYPE: the one thing to do next in this project. */
function Next({ project: p }: { project: ProjectSummary }) {
  if (p.connection === 'WAITING')
    return (
      <ButtonLink variant="primary" to={paths.connection(p.id)}>
        Connect the application
      </ButtonLink>
    );
  if (p.connection !== 'LIVE' && p.connection !== 'IDLE')
    return <ButtonLink to={paths.connection(p.id)}>Check the connection</ButtonLink>;
  return p.openProblems ? (
    <ButtonLink variant="primary" to={paths.problems(p.id)}>
      Choose fixes
    </ButtonLink>
  ) : (
    <ButtonLink to={paths.live(p.id)}>Open Live</ButtonLink>
  );
}
