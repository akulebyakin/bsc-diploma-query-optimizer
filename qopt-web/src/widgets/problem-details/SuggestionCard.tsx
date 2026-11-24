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
  primary,
  headingLevel,
}: {
  suggestion: Suggestion;
  projectId: number;
  primary: boolean;
  headingLevel: 3 | 4;
}) {
  const user = useCurrentUser();
  const mayVerify = can(user, 'verify');
  const tested = s.lastVerificationId != null && s.verdict != null;
  const Heading = headingLevel === 3 ? 'h3' : 'h4';
  return (
    <article className={styles.suggestion} aria-labelledby={`s-${s.id}`}>
      <div className={styles.suggestionHead}>
        <Heading id={`s-${s.id}`}>{s.title}</Heading>
        <Chip label={suggestionKinds[s.kind]} tone="neutral" icon="lightbulb" />
      </div>
      <code className={styles.change}>{s.change}</code>
      <div className={styles.suggestionFoot}>
        <span className={styles.chips}>
          {s.verdict ? <VerdictChip verdict={s.verdict} /> : null}
          <SuggestionStatusChip status={s.status} />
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
