import { useLocation } from 'react-router';
import { useConnection, useMembers, useProject, useProjectId, useRepository } from '@/entities/project';

import { useSnapshots } from '@/entities/snapshot';
import { paths } from '@/shared/config/routes';
import { formatDate } from '@/shared/lib/format';
import { ButtonLink, Chip, Embedded, InfoTip, PageHeader } from '@/shared/ui';
import { ConnectionPage } from './ConnectionPage';
import { MembersPage } from './MembersPage';
import { RepositoryPage } from './RepositoryPage';
import { SnapshotsPage } from './SnapshotsPage';
import styles from './Settings.module.css';

/** PROTOTYPE: what is set up, what is missing, and the one thing to do next. */
export function SettingsPage() {
  const id = useProjectId();
  const { pathname } = useLocation();
  const project = useProject(id).data;
  const connection = useConnection(id).data;
  const copies = useSnapshots(id).data?.items;
  const repository = useRepository(id).data;
  const members = useMembers(id).data;
  if (!project || !connection || !copies || !repository || !members)
    return <PageHeader title="Project settings" />;
  const connected = connection.queries > 0;
  const rows = [
    {
      name: 'Application',
      why: 'Sends its queries, so problems can be found.',
      done: connected,
      state: connection.state === 'SILENT' ? 'Stopped sending' : connected ? 'Connected' : 'Not connected',
      to: paths.connection(id),
      page: <ConnectionPage />,
      act: 'Connect the application',
    },
    {
      name: 'Database copy',
      why: 'Fixes are tested on it, never on production.',
      done: copies.length > 0,
      state: copies[0] ? `Added ${formatDate(copies[0].registeredAt)}` : 'No copy',
      to: paths.snapshots(id),
      page: <SnapshotsPage />,
      act: 'Add a database copy',
    },
    {
      name: 'GitHub',
      why: 'Creates pull requests with the fixes. Optional.',
      done: repository.repository !== null,
      state: repository.repository ?? 'Not connected',
      to: paths.repository(id),
      page: <RepositoryPage />,
      act: 'Connect GitHub',
    },
    {
      name: 'Members',
      why: 'Only they see this project.',
      done: true,
      state: `${members.length} people`,
      to: paths.members(id),
      page: <MembersPage />,
      act: 'Add a member',
    },
  ];
  // One bright button on the page: an open row has its own.
  const next = rows.some((r) => r.to === pathname) ? undefined : rows.find((r) => !r.done);
  return (
    <>
      <PageHeader title="Project settings" />
      <ul className={styles.rows}>
        {rows.map((r) => {
          const open = pathname === r.to;
          const first = r === next;
          return (
            <li key={r.name} className={open ? styles.open : undefined}>
              <div className={styles.rowText}>
                <b>{r.name}</b>
                <InfoTip>{r.why}</InfoTip>
              </div>
              <Chip
                label={r.state}
                tone={r.done ? 'success' : 'neutral'}
                icon={r.done ? 'circle-check' : 'circle'}
              />
              <ButtonLink
                to={open ? `/projects/${id}/settings` : r.to}
                variant={first ? 'primary' : 'secondary'}
                aria-label={first ? undefined : `${open ? 'Close' : 'Open'} ${r.name}`}
              >
                {first ? r.act : open ? 'Close' : 'Open'}
              </ButtonLink>
              {open ? (
                <Embedded.Provider value={true}>
                  <div className={styles.inside}>{r.page}</div>
                </Embedded.Provider>
              ) : null}
            </li>
          );
        })}
      </ul>
    </>
  );
}
