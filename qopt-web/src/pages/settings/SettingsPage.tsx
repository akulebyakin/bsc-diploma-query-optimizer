import type { ReactNode } from 'react';
import { useLocation } from 'react-router';
import { CONNECTION, useConnection, useMembers, useProjectId, useRepository } from '@/entities/project';
import { useSnapshots } from '@/entities/snapshot';
import { paths } from '@/shared/config/routes';
import { formatDate } from '@/shared/lib/format';
import { ButtonLink, Chip, InfoTip, PageHeader } from '@/shared/ui';
import { Connection } from './Connection';
import { Members } from './Members';
import { Repository } from './Repository';
import styles from './Settings.module.css';
import { Snapshots } from './Snapshots';

interface Row {
  name: string;
  why: string;
  to: string;
  /** Undefined while it loads or when it could not be loaded; the opened row says which. */
  state: string | undefined;
  done: boolean;
  content: ReactNode;
  act: string;
}

/** Project settings: what is set up, what is missing, and the one thing to do next (ADR 0109). */
export function SettingsPage() {
  const id = useProjectId();
  const { pathname } = useLocation();
  const connection = useConnection(id).data;
  const copies = useSnapshots(id).data?.items;
  const repository = useRepository(id).data;
  const members = useMembers(id).data;
  const rows: Row[] = [
    {
      name: 'Application',
      why: 'Sends its queries, so problems can be found. Values inside them, such as e-mail addresses, are replaced by ? first.',
      to: paths.connection(id),
      state: connection && CONNECTION[connection.state].label,
      done: connection?.state === 'LIVE' || connection?.state === 'IDLE',
      content: <Connection />,
      act: 'Connect the application',
    },
    {
      name: 'Database copy',
      why: 'Fixes are tested on it, never on production.',
      to: paths.snapshots(id),
      state: copies && (copies[0] ? `Added ${formatDate(copies[0].registeredAt)}` : 'No copy'),
      done: Boolean(copies?.length),
      content: <Snapshots />,
      act: 'Add a database copy',
    },
    {
      name: 'GitHub',
      why: 'Creates pull requests with the fixes. Optional.',
      to: paths.repository(id),
      state: repository && (repository.repository ?? 'Not connected'),
      done: Boolean(repository?.repository),
      content: <Repository />,
      act: 'Connect GitHub',
    },
    {
      name: 'Members',
      why: 'Only members and administrators see this project.',
      to: paths.members(id),
      state: members && (members.length === 1 ? '1 person' : `${members.length} people`),
      done: true,
      content: <Members />,
      act: 'Add a member',
    },
  ];
  // One bright button on the page: an opened row has its own.
  const next = rows.some((row) => row.to === pathname)
    ? undefined
    : rows.find((row) => row.state && !row.done);
  return (
    <>
      <PageHeader title="Project settings" />
      <ul className={styles.rows}>
        {rows.map((row) => {
          const open = row.to === pathname;
          return (
            <li key={row.name}>
              <div className={styles.rowText}>
                <h2>{row.name}</h2>
                <InfoTip>{row.why}</InfoTip>
              </div>
              {row.state ? (
                <Chip
                  label={row.state}
                  tone={row.done ? 'success' : 'neutral'}
                  icon={row.done ? 'circle-check' : 'circle'}
                />
              ) : null}
              {row === next ? (
                <ButtonLink to={row.to} variant="primary">
                  {row.act}
                </ButtonLink>
              ) : (
                <ButtonLink
                  to={open ? paths.settings(id) : row.to}
                  aria-expanded={open}
                  aria-label={`${open ? 'Close' : 'Open'} ${row.name}`}
                >
                  {open ? 'Close' : 'Open'}
                </ButtonLink>
              )}
              {open ? <div className={styles.inside}>{row.content}</div> : null}
            </li>
          );
        })}
      </ul>
    </>
  );
}
