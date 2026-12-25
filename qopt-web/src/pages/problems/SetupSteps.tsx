import { Link } from 'react-router';
import { useProject } from '@/entities/project';
import { useVerifications } from '@/entities/verification';
import { paths } from '@/shared/config/routes';
import { Icon } from '@/shared/ui';
import styles from './SetupSteps.module.css';

/** The way from a new project to a tested suggestion; gone once every step is done (ADR 0074). */
export function SetupSteps({ projectId, connected }: { projectId: number; connected: boolean }) {
  const project = useProject(projectId);
  const verifications = useVerifications(projectId);
  if (!project.data || !verifications.data) return null;
  const steps = [
    { label: 'Connect the application', to: paths.connection(projectId), done: connected },
    { label: 'Add a database copy', to: paths.snapshots(projectId), done: project.data.hasSnapshot },
    { label: 'Test a suggestion', to: paths.suggestions(projectId), done: verifications.data.length > 0 },
  ];
  if (steps.every((s) => s.done)) return null;
  return (
    <ol className={styles.steps} aria-label="Setup">
      {steps.map((s) => (
        <li key={s.label} data-done={s.done || undefined}>
          <Icon name={s.done ? 'check' : 'circle'} />
          {s.done ? (
            <>
              {s.label}
              <span className="visually-hidden">, done</span>
            </>
          ) : (
            <Link to={s.to}>{s.label}</Link>
          )}
        </li>
      ))}
    </ol>
  );
}
