import { useState, type ReactNode } from 'react';
import { Link, useNavigate } from 'react-router';
import { ConnectionBadge, useProjects } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { RegisterProjectDialog } from '@/features/register-project';
import { E } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatAgo, formatCount, formatDate } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { Button, EmptyState, InlineError, PageHeader, SkeletonRows, Table, tableStyles } from '@/shared/ui';

/** SCR-02 Projects: connected applications and "Register project" for administrators (SC1.2). */
export function ProjectsList({ title, tabs }: { title: string; tabs?: ReactNode }) {
  const user = useCurrentUser();
  const navigate = useNavigate();
  const projects = useProjects();
  const [registering, setRegistering] = useState(false);
  const showSkeleton = useDelayedFlag(projects.isPending);
  const mayRegister = can(user, 'registerProject');
  const registerButton = mayRegister ? (
    <Button variant="primary" icon="plus" onClick={() => setRegistering(true)}>
      Register project
    </Button>
  ) : null;

  return (
    <>
      <PageHeader
        title={title}
        subtitle="Applications that send their queries to the platform."
        actions={registerButton}
      />
      {tabs}
      {projects.isError ? (
        <InlineError noun="projects" onRetry={() => void projects.refetch()} retrying={projects.isFetching} />
      ) : projects.isPending ? (
        showSkeleton ? (
          <SkeletonRows rows={3} label="Loading projects" />
        ) : null
      ) : projects.data.length === 0 ? (
        <EmptyState message={mayRegister ? E.E01 : E.E02} action={registerButton} />
      ) : (
        <Table caption="Projects">
          <thead>
            <tr>
              <th scope="col">Name</th>
              <th scope="col">Connection</th>
              <th scope="col">Last data</th>
              <th scope="col" className={tableStyles.num}>
                Queries in the last 24 hours
              </th>
              <th scope="col" className={tableStyles.num}>
                Open problems
              </th>
              <th scope="col">Registered</th>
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
                </td>
                <td>{p.lastDataAt ? formatAgo(p.lastDataAt) : '-'}</td>
                <td className={tableStyles.num}>{formatCount(p.queriesLast24h)}</td>
                <td className={tableStyles.num}>{formatCount(p.openProblems)}</td>
                <td>{formatDate(p.registeredAt)}</td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
      <RegisterProjectDialog open={registering} onClose={() => setRegistering(false)} />
    </>
  );
}
