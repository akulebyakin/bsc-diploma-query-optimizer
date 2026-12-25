import { Link } from 'react-router';
import { useProject } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { SuggestionStatusChip, VerdictChip, verdicts } from '@/entities/suggestion';
import { ExplainSuggestionButton } from '@/features/ask-assistant';
import type { Suggestion } from '@/shared/api';
import { ERR, I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatDuration, formatMs } from '@/shared/lib/format';
import { ButtonLink, Dumbbell, toneColor } from '@/shared/ui';
import styles from './ProblemDetails.module.css';

/** One suggestion: kind, change, status or verdict, and the next action (SCR-06 suggestions panel). */
export function SuggestionCard({
  suggestion: s,
  projectId,
  problemId,
  onExplain,
  primary,
  headingLevel,
}: {
  suggestion: Suggestion;
  projectId: number;
  /** The problem the card is shown for; the other problems of the suggestion are linked (ADR 0034). */
  problemId: number;
  /** The pane explains the suggestion in place; without it the chat is a dialog. */
  onExplain?: () => void;
  primary: boolean;
  headingLevel: 3 | 4;
}) {
  const user = useCurrentUser();
  const mayVerify = can(user, 'verify');
  const noCopy = useProject(projectId).data?.hasSnapshot === false;
  const tested = s.lastVerificationId != null && s.verdict != null;
  const Heading = headingLevel === 3 ? 'h3' : 'h4';
  const others = s.problemIds.filter((id) => id !== problemId);
  const resultHref =
    tested && s.lastVerificationId ? paths.verification(projectId, s.lastVerificationId) : null;
  const decided = s.status === 'ACCEPTED' || s.status === 'REJECTED';
  const open = !decided && !s.runningVerificationId;
  // One reason at a time: the statement first, it holds for every role and project.
  const blocked = !open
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
  return (
    <article className={styles.suggestion} aria-labelledby={`s-${s.id}`}>
      <div className={styles.suggestionMain}>
        <Heading id={`s-${s.id}`}>{resultHref ? <Link to={resultHref}>{s.title}</Link> : s.title}</Heading>
        <code className={styles.change}>{s.change}</code>
        <ExplainSuggestionButton
          projectId={projectId}
          problemId={problemId}
          suggestionId={s.id}
          title={s.title}
          onOpen={onExplain}
        />
      </div>
      <span className={styles.suggestionSide}>
        {s.verdict === 'IMPROVES' && s.speedup ? (
          <span className={styles.faster}>{`${s.speedup.toFixed(1)}× faster`}</span>
        ) : s.verdict ? (
          <VerdictChip verdict={s.verdict} />
        ) : null}
        {decided ? <SuggestionStatusChip status={s.status} /> : null}
        {s.runningVerificationId ? (
          <Link to={paths.verification(projectId, s.runningVerificationId)}>{ERR.ERR06}</Link>
        ) : open && !blocked ? (
          <ButtonLink
            to={paths.verify(projectId, s.id)}
            variant={tested ? 'ghost' : primary ? 'primary' : 'secondary'}
          >
            {tested ? 'Verify again' : 'Verify'}
          </ButtonLink>
        ) : null}
      </span>
      {s.verdict && s.beforeMedianMs != null && s.afterMedianMs != null ? (
        <div className={styles.compare}>
          <span
            className={styles.compareAfter}
            style={{ color: `var(--color-${verdicts[s.verdict].tone}-text)` }}
          >
            {formatDuration(s.afterMedianMs)}
          </span>
          <Dumbbell
            className={styles.compareBar}
            before={s.beforeMedianMs}
            after={s.afterMedianMs}
            max={Math.max(s.beforeMedianMs, s.afterMedianMs) / 0.92}
            color={toneColor(verdicts[s.verdict].tone)}
            label={`Typical time per request ${formatMs(s.beforeMedianMs)} before, ${formatMs(s.afterMedianMs)} after`}
          />
          <span className={styles.compareBefore}>{formatDuration(s.beforeMedianMs)}</span>
        </div>
      ) : null}
      {others.length > 0 ? (
        <p className={styles.note}>
          {`Also addresses ${others.length} other ${others.length === 1 ? 'problem' : 'problems'}: `}
          {others.map((id, i) => (
            <span key={id}>
              {i > 0 ? ', ' : null}
              <Link to={paths.problem(projectId, id)}>Problem {id}</Link>
            </span>
          ))}
          . One verification and one decision cover all of them.
        </p>
      ) : null}
      {blocked ? (
        <p className={styles.note}>
          <button type="button" disabled className={styles.disabledButton} aria-describedby={`why-${s.id}`}>
            Verify
          </button>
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
    </article>
  );
}
