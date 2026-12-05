import { CancelVerificationButton } from '@/features/cancel-verification';
import { verificationSteps } from '@/entities/verification';
import type { Verification } from '@/shared/api';
import { ERR, I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';
import { Banner, ButtonLink, Icon } from '@/shared/ui';
import styles from './VerificationProgress.module.css';

const stepTitles = [
  'Starting a fresh database copy',
  'Running without the change',
  'Running with the change',
  'Computing the verdict',
];

function timeLeft(seconds: number | null | undefined): string | null {
  if (seconds == null) return null;
  if (seconds < 60) return 'Less than a minute left';
  return `About ${Math.round(seconds / 60)} min left`;
}

/** SCR-08 states: Queued, Running (4 steps), Failed, Not started, Cancelled. DONE is shown by the result view. */
export function VerificationProgress({
  verification: v,
  projectId,
}: {
  verification: Verification;
  projectId: number;
}) {
  const steps = verificationSteps(v.repetitions);
  const problemHref = paths.problem(projectId, v.problemId);
  const retryHref = paths.verify(projectId, v.suggestionId);
  const step = v.step ?? 0;
  const announcement =
    v.status === 'RUNNING' && step
      ? `Step ${step} of 4: ${stepTitles[step - 1] ?? ''}`
      : v.status === 'QUEUED'
        ? 'Waiting for a free worker'
        : '';

  if (v.status === 'FAILED') {
    return (
      <div className={styles.card}>
        <Banner tone="error" title="Verification failed">
          {ERR.ERR10(v.failureReason ?? 'an unknown error')}
        </Banner>
        <div className={styles.actions}>
          <ButtonLink to={retryHref} variant="primary">
            Try again
          </ButtonLink>
          <ButtonLink to={problemHref}>Back to problem</ButtonLink>
        </div>
      </div>
    );
  }
  if (v.status === 'REFUSED') {
    return (
      <div className={styles.card}>
        <Banner tone="error" title="Verification not started">
          {ERR.ERR12(v.failureReason ?? 'an unknown reason')}
        </Banner>
        <ButtonLink to={problemHref}>Back to problem</ButtonLink>
      </div>
    );
  }
  if (v.status === 'CANCELLED') {
    return (
      <div className={styles.card}>
        <Banner tone="info">{I.I07}</Banner>
        <ButtonLink to={retryHref} variant="primary">
          Verify again
        </ButtonLink>
      </div>
    );
  }

  // queuePosition 1 = the next job of the worker (contract), so the jobs ahead are one fewer
  const ahead = Math.max(0, (v.queuePosition ?? 1) - 1);
  const percent =
    v.status === 'RUNNING' && step
      ? Math.min(100, Math.round(((step - 1) / 4) * 100 + ((v.run ?? 0) / Math.max(1, v.repetitions)) * 25))
      : 0;
  return (
    <div className={styles.card}>
      <p className="visually-hidden" aria-live="polite">
        {announcement}
      </p>
      {v.status === 'QUEUED' ? (
        <p className={styles.queued}>
          <Icon name="loader-circle" />
          Waiting for a free worker. {ahead} verification{ahead === 1 ? '' : 's'} ahead.
        </p>
      ) : (
        <>
          <div className={styles.progressHead}>
            <span>
              Step {step} of 4: {stepTitles[step - 1]}
              {v.run ? `, run ${v.run} of ${v.repetitions}` : ''}
            </span>
            <span className={styles.left}>{timeLeft(v.secondsLeft)}</span>
          </div>
          <div
            className={styles.bar}
            role="progressbar"
            aria-label="Verification progress"
            aria-valuemin={0}
            aria-valuemax={100}
            aria-valuenow={percent}
          >
            <span style={{ width: `${percent}%` }} />
          </div>
        </>
      )}
      <ol className={styles.steps}>
        {steps.map((text, i) => {
          const n = i + 1;
          const state = v.status === 'QUEUED' || n > step ? 'waiting' : n < step ? 'done' : 'current';
          return (
            <li
              key={text}
              className={cx(styles.step, styles[state])}
              aria-current={state === 'current' ? 'step' : undefined}
            >
              <Icon
                name={state === 'done' ? 'circle-check' : state === 'current' ? 'loader-circle' : 'circle'}
              />
              <span>{text}</span>
              {state === 'current' ? (
                <span className={styles.badge}>In progress</span>
              ) : state === 'done' ? (
                <span className="visually-hidden">Done</span>
              ) : null}
            </li>
          );
        })}
      </ol>
      <p className={styles.note}>
        You can leave this page. The verification continues and its result appears under Verifications.
      </p>
      <p className={styles.note}>
        <Icon name="shield-check" /> The production database is not touched.
      </p>
      <div className={styles.actions}>
        <CancelVerificationButton verification={v} />
      </div>
    </div>
  );
}
