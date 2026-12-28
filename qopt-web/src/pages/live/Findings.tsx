import { Link } from 'react-router';
import { ProblemTypeChip } from '@/entities/problem';
import { verdicts } from '@/entities/suggestion';
import type { EndpointSuggestion, EndpointTimes } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { Icon } from '@/shared/ui';
import { plural } from './figures';
import styles from './LivePage.module.css';

/** A tested suggestion opens its result, another one the problem it belongs to, as in the list of suggestions. */
const suggestionPath = (projectId: number, s: EndpointSuggestion) =>
  s.verdict && s.lastVerificationId
    ? paths.verification(projectId, s.lastVerificationId)
    : paths.problem(projectId, s.problemId);

/**
 * "2 problems" and "3 suggestions" of an endpoint. One finding opens at once; several problems open the filtered
 * list, several suggestions the endpoint's details, which name them.
 */
export function FoundLinks({
  projectId,
  endpoint: e,
  detailsHref,
}: {
  projectId: number;
  endpoint: EndpointTimes;
  detailsHref: string;
}) {
  const [problem] = e.problems;
  const [suggestion] = e.suggestions;
  if (!problem && !suggestion) return <span className={styles.secondary}>None</span>;
  return (
    <span className={styles.found}>
      {problem ? (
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
      ) : null}
      {suggestion ? (
        <Link
          className={styles.suggestionsLink}
          to={e.suggestions.length === 1 ? suggestionPath(projectId, suggestion) : detailsHref}
        >
          <span>
            <Icon name="lightbulb" />
            {plural(e.suggestions.length, 'suggestion')}
          </span>
        </Link>
      ) : null}
    </span>
  );
}

/** The problems and suggestions of the endpoint by name. */
export function FindingLists({ projectId, endpoint: e }: { projectId: number; endpoint: EndpointTimes }) {
  if (e.problems.length === 0 && e.suggestions.length === 0)
    return <p className={styles.secondary}>No problems found.</p>;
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
      {e.suggestions.length > 0 ? (
        <section className={styles.findings} aria-label="Suggestions">
          <h3>Suggestions</h3>
          {e.suggestions.map((s) => {
            const verdict = s.verdict ? verdicts[s.verdict] : null;
            return (
              <Link key={s.id} to={suggestionPath(projectId, s)}>
                <span className={styles.findingTitle}>{s.title}</span>
                <span className={styles.gain} data-verdict={s.verdict ?? undefined} title={verdict?.label}>
                  {verdict ? (s.speedup ? `${s.speedup.toFixed(1)}×` : verdict.label) : 'Not tested'}
                </span>
                <Icon name="chevron-right" />
              </Link>
            );
          })}
        </section>
      ) : null}
    </>
  );
}
