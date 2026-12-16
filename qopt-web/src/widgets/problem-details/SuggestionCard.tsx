import { Link } from 'react-router';
import { can, useCurrentUser } from '@/entities/session';
import { SuggestionStatusChip, suggestionKinds, VerdictChip } from '@/entities/suggestion';
import type { Suggestion } from '@/shared/api';
import { ERR, I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { ButtonLink, Chip } from '@/shared/ui';
import styles from './ProblemDetails.module.css';

/** One suggestion: kind, change, status or verdict, and the next action (SCR-06 suggestions panel). */
export function SuggestionCard({
  suggestion: s,
  projectId,
  problemId,
  primary,
  headingLevel,
}: {
  suggestion: Suggestion;
  projectId: number;
  /** The problem the card is shown for; the other problems of the suggestion are linked (ADR 0034). */
  problemId: number;
  primary: boolean;
  headingLevel: 3 | 4;
}) {
  const user = useCurrentUser();
  const mayVerify = can(user, 'verify');
  const tested = s.lastVerificationId != null && s.verdict != null;
  const Heading = headingLevel === 3 ? 'h3' : 'h4';
  const others = s.problemIds.filter((id) => id !== problemId);
  return (
    <article className={styles.suggestion} aria-labelledby={`s-${s.id}`}>
      <div className={styles.suggestionHead}>
        <Heading id={`s-${s.id}`}>{s.title}</Heading>
        <Chip label={suggestionKinds[s.kind]} tone="neutral" icon="lightbulb" />
      </div>
      <code className={styles.change}>{s.change}</code>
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
      <div className={styles.suggestionFoot}>
        <span className={styles.chips}>
          {s.verdict ? <VerdictChip verdict={s.verdict} /> : null}
          {/* "Tested" next to a verdict says nothing new; decisions and "Not tested" still show. */}
          {s.verdict && s.status === 'VERIFIED' ? null : <SuggestionStatusChip status={s.status} />}
        </span>
        <span className={styles.actions}>
          {tested && s.lastVerificationId ? (
            <ButtonLink to={paths.verification(projectId, s.lastVerificationId)} variant="secondary">
              Open result
            </ButtonLink>
          ) : null}
          {s.runningVerificationId ? (
            <Link to={paths.verification(projectId, s.runningVerificationId)}>{ERR.ERR06}</Link>
          ) : mayVerify && !s.changesData && s.status !== 'ACCEPTED' && s.status !== 'REJECTED' ? (
            <ButtonLink
              to={paths.verify(projectId, s.id)}
              variant={primary && !tested ? 'primary' : 'secondary'}
            >
              {tested ? 'Verify again' : 'Verify'}
            </ButtonLink>
          ) : null}
        </span>
      </div>
      {mayVerify && s.changesData ? (
        <p className={styles.note}>
          <button type="button" disabled className={styles.disabledButton} aria-describedby={`i06-${s.id}`}>
            Verify
          </button>
          <span id={`i06-${s.id}`}>{I.I06}</span>
        </p>
      ) : null}
    </article>
  );
}
