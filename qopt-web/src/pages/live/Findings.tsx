import { Link } from 'react-router';
import { ProblemTypeChip } from '@/entities/problem';
import type { EndpointTimes } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { Icon } from '@/shared/ui';
import { plural } from './figures';
import styles from './LivePage.module.css';

/** "2 problems" of an endpoint; the fixes are in the problems. */
export function FoundLinks({ projectId, endpoint: e }: { projectId: number; endpoint: EndpointTimes }) {
  const [problem] = e.problems;
  if (!problem) return <span className={styles.secondary}>None</span>;
  return (
    <span className={styles.found}>
      <Link
        className={styles.problemsLink}
        to={
          e.problems.length === 1
            ? paths.problem(projectId, problem.id)
            : `${paths.problems(projectId)}?${new URLSearchParams({ endpoint: e.name, period: '30d' })}`
        }
      >
        <span>
          <Icon name="circle-alert" />
          {plural(e.problems.length, 'problem')}
        </span>
      </Link>
    </span>
  );
}

/** The problems of the endpoint by name. */
export function FindingLists({ projectId, endpoint: e }: { projectId: number; endpoint: EndpointTimes }) {
  if (e.problems.length === 0) return <p className={styles.secondary}>No problems found.</p>;
  return (
    <>
      {e.problems.length > 0 ? (
        <section className={styles.findings} aria-label="Problems">
          <h3>Problems</h3>
          {e.problems.map((p) => (
            <Link key={p.id} to={paths.problem(projectId, p.id)}>
              <ProblemTypeChip type={p.type} />
              <span className={styles.findingTitle}>{p.title}</span>
              <Icon name="chevron-right" />
            </Link>
          ))}
        </section>
      ) : null}
    </>
  );
}
