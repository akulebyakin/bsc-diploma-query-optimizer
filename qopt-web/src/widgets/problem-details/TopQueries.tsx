import { can, useCurrentUser } from '@/entities/session';
import { useProject } from '@/entities/project';
import type { ProblemDetail, TopQuery } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { formatQueries } from '@/shared/lib/format';
import { describeStatement } from '@/shared/lib/statement';
import { ButtonLink } from '@/shared/ui';
import { Bar } from './Bar';
import { FixResult } from './FixResult';
import { factNumber, statementNoun } from './model';
import { Section } from './Section';
import styles from './ProblemDetails.module.css';

/** The fix of one query: its name, whether it was tested and the next step. */
function Fix({ query: q, projectId, mayTest }: { query: TopQuery; projectId: number; mayTest: boolean }) {
  const s = q.suggestion;
  const problem = q.problem ? paths.problem(projectId, q.problem.id) : null;
  if (!s)
    return problem && q.problem ? (
      <>
        <span className={styles.fixTitle}>{q.problem.title}</span>
        <ButtonLink to={problem} className={styles.action} aria-label={`Open problem: ${q.problem.title}`}>
          Open problem
        </ButtonLink>
      </>
    ) : null;
  const test = !s.verdict && mayTest && /^\s*(select|with)\b/i.test(q.query);
  const to = test
    ? paths.verify(projectId, s.id)
    : (problem ?? (s.lastVerificationId ? paths.verification(projectId, s.lastVerificationId) : null));
  return (
    <>
      <span className={styles.fixTitle}>
        {s.title}
        <FixResult fix={s} />
      </span>
      {to ? (
        <ButtonLink
          to={to}
          variant={s.verdict === 'IMPROVES' ? 'primary' : 'secondary'}
          className={styles.action}
          aria-label={`${test ? 'Test fix' : 'Open fix'}: ${s.title}`}
        >
          {test ? 'Test fix' : 'Open fix'}
        </ButtonLink>
      ) : null}
    </>
  );
}

/** "Where the 44 come from": the most repeated queries of a chatty request, each with its own fix (ADR 0081). */
export function TopQueries({
  problem: p,
  projectId,
  level,
}: {
  problem: ProblemDetail;
  projectId: number;
  level: 2 | 3;
}) {
  const mayVerify = can(useCurrentUser(), 'verify');
  const hasCopy = useProject(projectId).data?.hasSnapshot !== false;
  if (p.topQueries.length === 0) return null;
  const total = p.measure?.value ?? factNumber(p, 'statements_median');
  const listed = p.topQueries.reduce((sum, q) => sum + q.perRequest, 0);
  const rest = total === null ? 0 : Math.round(total - listed);
  const restQueries = (factNumber(p, 'distinct_statements') ?? 0) - p.topQueries.length;
  const max = Math.max(...p.topQueries.map((q) => q.perRequest), rest);
  return (
    <Section
      title={total === null ? 'Where they come from' : `Where the ${formatQueries(total)} come from`}
      info="How many times each query runs in one request, on average."
      level={level}
    >
      <ul className={styles.top}>
        {p.topQueries.map((q, i) => {
          const { table, by } = describeStatement(q.query);
          const noun = statementNoun({ ...p, query: q.query });
          const fixed = Boolean(q.problem ?? q.suggestion);
          return (
            <li key={i} data-fix={fixed ? '' : undefined}>
              <span className={styles.topName} title={q.query}>
                <b>{table ?? 'query'}</b>
                {noun === 'query' ? null : ` ${noun}`}
                {by ? ` by ${by}` : null}
              </span>
              <span className={styles.topCount}>
                <b>{formatQueries(q.perRequest)}</b>
                <Bar
                  value={q.perRequest / max}
                  color={fixed ? 'var(--color-chart-repeated)' : 'var(--color-border-control)'}
                />
              </span>
              <span className={styles.topFix}>
                <Fix query={q} projectId={projectId} mayTest={mayVerify && hasCopy} />
              </span>
            </li>
          );
        })}
        {rest >= 1 ? (
          <li>
            <span className={styles.topName}>
              <b>other</b>
              {restQueries > 0 ? ` ${restQueries} ${restQueries === 1 ? 'query' : 'queries'}` : null}
            </span>
            <span className={styles.topCount}>
              <b>{rest}</b>
              <Bar value={rest / max} color="var(--color-border-control)" />
            </span>
            <span className={styles.topFix} />
          </li>
        ) : null}
      </ul>
    </Section>
  );
}
