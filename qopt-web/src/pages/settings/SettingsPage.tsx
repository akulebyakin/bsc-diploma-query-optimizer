import { useConnection, useMembers, useProject, useProjectId, useRepository } from '@/entities/project';

import { useSnapshots } from '@/entities/snapshot';
import { paths } from '@/shared/config/routes';
import { formatDate } from '@/shared/lib/format';
import { ButtonLink, Chip, NextStep, PageHeader } from '@/shared/ui';
import styles from './Settings.module.css';

/** PROTOTYPE: what is set up, what is missing, and the one thing to do next. */
export function SettingsPage() {
  const id = useProjectId();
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
      act: 'Connect the application',
    },
    {
      name: 'Database copy',
      why: 'Fixes are tested on it, never on production.',
      done: copies.length > 0,
      state: copies[0] ? `Added ${formatDate(copies[0].registeredAt)}` : 'No copy',
      to: paths.snapshots(id),
      act: 'Add a database copy',
    },
    {
      name: 'GitHub',
      why: 'Creates pull requests with the fixes. Optional.',
      done: repository.repository !== null,
      state: repository.repository ?? 'Not connected',
      to: paths.repository(id),
      act: 'Connect GitHub',
    },
    {
      name: 'Members',
      why: 'Only they see this project.',
      done: true,
      state: `${members.length} people`,
      to: paths.members(id),
      act: 'Add a member',
    },
  ];
  const next = rows.find((r) => !r.done);
  return (
    <>
      <PageHeader title="Project settings" subtitle={project.name} />
      {next ? (
        <NextStep label="Next" title={next.act} note={next.why}>
          <ButtonLink variant="primary" to={next.to}>
            {next.act}
          </ButtonLink>
        </NextStep>
      ) : (
        <NextStep turn="done" title="Everything is set up">
          <ButtonLink variant="primary" to={paths.problems(id)}>
            Open problems
          </ButtonLink>
        </NextStep>
      )}
      <ul className={styles.rows}>
        {rows.map((r) => (
          <li key={r.name}>
            <div className={styles.rowText}>
              <b>{r.name}</b>
              <span>{r.why}</span>
            </div>
            <Chip
              label={r.state}
              tone={r.done ? 'success' : 'neutral'}
              icon={r.done ? 'circle-check' : 'circle'}
            />
            <ButtonLink to={r.to} aria-label={`Open ${r.name}`}>
              Open
            </ButtonLink>
          </li>
        ))}
      </ul>
    </>
  );
}
