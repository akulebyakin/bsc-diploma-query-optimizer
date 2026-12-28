import { Link } from 'react-router';
import { useProject } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { SuggestionStatusChip } from '@/entities/suggestion';
import { AddToPlanButton } from '@/features/plan-fix';
import type { ProblemDetail, Suggestion } from '@/shared/api';
import { ERR, I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatMs } from '@/shared/lib/format';
import { ButtonLink, CodeLine } from '@/shared/ui';
import { Bar } from './Bar';
import { FixChoice } from './FixChoice';
import { FixResult } from './FixResult';
import styles from './ProblemDetails.module.css';

const AFTER = {
  IMPROVES: { bar: 'var(--color-success-strong)', text: 'var(--color-success-text)' },
  NEUTRAL: { bar: 'var(--color-border-control)', text: 'inherit' },
  INCONCLUSIVE: { bar: 'var(--color-border-control)', text: 'inherit' },
  DEGRADES: { bar: 'var(--color-danger-strong)', text: 'var(--color-danger-text)' },
} as const;

/** One fix (ADR 0081): name and test result, the change, time now and after, and the next step. */
export function SuggestionCard({
  suggestion: s,
  projectId,
  problem,
  plannable = true,
  lead = true,
  headingLevel,
}: {
  suggestion: Suggestion;
  projectId: number;
  /** The problem the card is shown for; the other problems of the suggestion are linked (ADR 0034). */
  problem: ProblemDetail;
  /** False for a problem that will not be fixed (ADR 0099): no "Add to plan". */
  plannable?: boolean;
  /** The fix to start with: only its next step is a bright button. */
  lead?: boolean;
  headingLevel: 3 | 4;
}) {
  const user = useCurrentUser();
  const mayVerify = can(user, 'verify');
  const noCopy = useProject(projectId).data?.hasSnapshot === false;
  const Heading = headingLevel === 3 ? 'h3' : 'h4';
  const others = s.problemIds.filter((id) => id !== problem.id);
  const resultHref =
    s.lastVerificationId != null && s.verdict != null
      ? paths.verification(projectId, s.lastVerificationId)
      : null;
  const decided = s.status === 'ACCEPTED' || s.status === 'REJECTED';
  // One reason at a time: the statement first, it holds for every role and project.
  const blocked =
    resultHref || decided || s.runningVerificationId
      ? null
      : s.changesData
        ? { text: I.I06 }
        : !mayVerify
          ? {
              text: I.I18,
              link: can(user, 'administer') ? { to: paths.adminUsers, label: 'Change roles' } : undefined,
            }
          : noCopy
            ? {
                text: I.I19,
                link: can(user, 'addSnapshot')
                  ? { to: paths.snapshots(projectId), label: 'Add database copy' }
                  : undefined,
              }
            : null;
  const { beforeMedianMs: before, afterMedianMs: after } = s;
  const compared = s.verdict && before != null && after != null ? AFTER[s.verdict] : null;
  return (
    <article className={styles.suggestion} aria-labelledby={`s-${s.id}`}>
      <div className={styles.suggestionHead}>
        <Heading id={`s-${s.id}`}>{s.title}</Heading>
        <FixResult fix={s} />
        {decided ? <SuggestionStatusChip status={s.status} /> : null}
      </div>
      <div className={styles.suggestionBody}>
        <div className={styles.change}>
          <CodeLine code={s.change} copyLabel={`Copy the fix: ${s.title}`} />
        </div>
        {compared && before != null && after != null ? (
          <dl className={styles.nowAfter} aria-label="Typical database time per request">
            <div>
              <dt>Now</dt>
              <dd>
                <Bar value={before / Math.max(before, after)} color="var(--color-chart-before)" />
                <b>{formatMs(before)}</b>
              </dd>
            </div>
            <div>
              <dt>After</dt>
              <dd>
                <Bar value={after / Math.max(before, after)} color={compared.bar} />
                <b style={{ color: compared.text }}>{formatMs(after)}</b>
              </dd>
            </div>
          </dl>
        ) : null}
        <div className={styles.fixActions}>
          {s.runningVerificationId ? (
            <Link to={paths.verification(projectId, s.runningVerificationId)}>{ERR.ERR06}</Link>
          ) : resultHref ? (
            <ButtonLink
              to={resultHref}
              variant={lead && plannable ? 'primary' : 'secondary'}
              className={styles.action}
              aria-label={`Open fix: ${s.title}`}
            >
              Open fix
            </ButtonLink>
          ) : blocked ? (
            <button
              type="button"
              disabled
              className={styles.disabledButton}
              aria-label={`Test fix: ${s.title}`}
              aria-describedby={`why-${s.id}`}
            >
              Test fix
            </button>
          ) : decided ? null : (
            <ButtonLink
              to={paths.verify(projectId, s.id)}
              variant={lead && plannable ? 'primary' : 'secondary'}
              className={styles.action}
              aria-label={`Test fix: ${s.title}`}
            >
              Test fix
            </ButtonLink>
          )}
          {lead ? (
            <FixChoice
              problem={problem}
              projectId={projectId}
              suggestionId={s.id}
              title={s.title}
              bright={Boolean(blocked) || (decided && !resultHref)}
            />
          ) : plannable ? (
            <AddToPlanButton
              projectId={projectId}
              suggestionId={s.id}
              problemId={s.problemId}
              title={s.title}
              className={styles.action}
              variant="ghost"
            />
          ) : null}
        </div>
      </div>
      {blocked ? (
        <p className={styles.note}>
          <span id={`why-${s.id}`}>
            {blocked.text}
            {blocked.link ? (
              <>
                {' '}
                <Link to={blocked.link.to}>{blocked.link.label}</Link>
              </>
            ) : null}
          </span>
        </p>
      ) : null}
      {others.length > 0 ? (
        <p className={styles.note}>
          <span>
            {`Also addresses ${others.length} other ${others.length === 1 ? 'problem' : 'problems'}: `}
            {others.map((id, i) => (
              <span key={id}>
                {i > 0 ? ', ' : null}
                <Link to={paths.problem(projectId, id)}>Problem {id}</Link>
              </span>
            ))}
            . One verification and one decision cover all of them.
          </span>
        </p>
      ) : null}
    </article>
  );
}
