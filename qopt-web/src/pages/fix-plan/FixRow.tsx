import { useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import {
  effect,
  FixChange,
  noTestReason,
  shortTitle,
  useMarkCodeChanged,
  useRemovePlannedFix,
  useUndoCodeChanged,
} from '@/entities/fix-plan';
import { useProject } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { TestProgress } from '@/entities/verification';
import { useTestFix } from '@/features/plan-fix';
import type { PlannedFix } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';
import { Button, ButtonLink, Chip, ConfirmDialog, IconButton, InfoTip } from '@/shared/ui';
import styles from './FixPlanPage.module.css';

/** One fix: what it changes, the number it is about, and where it stands. */
export function FixRow({
  projectId,
  fix,
  chosen,
  onChoose,
  checked,
  locked,
  onRemoved,
  waiting,
  children,
}: {
  projectId: number;
  fix: PlannedFix;
  chosen?: boolean;
  onChoose?: () => void;
  /** In "Check live": the code was changed, with the way back. */
  checked?: boolean;
  /** In an open pull request: the fix leaves the plan only with it. */
  locked?: boolean;
  onRemoved?: (fix: PlannedFix) => void;
  /** Merged, but the application has not started again. */
  waiting?: boolean;
  children?: ReactNode;
}) {
  const s = fix.suggestion;
  const title = shortTitle(fix.title);
  const user = useCurrentUser();
  const remove = useRemovePlannedFix(projectId);
  const [asking, setAsking] = useState(false);
  const live = fix.step === 'CHECK_LIVE';
  const mayChange = can(user, 'verify');
  const noChange = live && fix.live === 'NO_CHANGE';
  const again = useMarkCodeChanged(projectId);
  const undo = useUndoCodeChanged(projectId);
  const drop = () => remove.mutate(fix.id, { onSuccess: () => onRemoved?.(fix) });
  const test = fix.runningVerificationId ?? s?.lastVerificationId;
  const numbers = effect(fix);
  return (
    <li
      className={cx(
        styles.fix,
        children || fix.step === 'TESTING' ? styles.tall : null,
        onChoose && !chosen && styles.off,
      )}
    >
      {onChoose ? (
        <label className={styles.tick}>
          <input type="checkbox" checked={chosen} onChange={onChoose} aria-label={`Select: ${title}`} />
        </label>
      ) : null}
      <div className={styles.fixText}>
        <Link
          to={paths.problem(projectId, fix.problemId)}
          title={fix.problemTitle}
          className={styles.fixTitle}
        >
          {title}
        </Link>
        <div className={styles.fixState}>
          {waiting ? (
            <Chip label="Not running yet" tone="neutral" icon="circle" />
          ) : test ? (
            <Link to={paths.verification(projectId, test)} className={styles.testLink}>
              <FixChip fix={fix} />
            </Link>
          ) : (
            <FixChip fix={fix} />
          )}
          {checked && mayChange ? (
            <Button loading={undo.isPending} onClick={() => undo.mutate(fix.id)}>
              Not in the code yet
            </Button>
          ) : null}
          {fix.step === 'TEST' && mayChange ? <StartTest projectId={projectId} fix={fix} /> : null}
          {noChange ? (
            <InfoTip label="What does it mean?">
              New requests look the same as before the change. Make sure that the application runs the new
              code, then check again and repeat the requests. Still the same? Open the problem and choose
              another fix.
            </InfoTip>
          ) : null}
          {noChange && mayChange ? (
            <Button loading={again.isPending} onClick={() => again.mutate([fix.id])}>
              Check again
            </Button>
          ) : null}
          {fix.step === 'CANNOT_TEST' ? <InfoTip label="Why?">{noTestReason(Boolean(s))}</InfoTip> : null}
          {s && s.verdict === 'INCONCLUSIVE' && !live && mayChange ? (
            <ButtonLink to={paths.verify(projectId, s.id)}>Test again</ButtonLink>
          ) : null}
          {fix.step === 'NO_EFFECT' ? (
            <ButtonLink to={paths.problem(projectId, fix.problemId)}>Choose another fix</ButtonLink>
          ) : null}
          {numbers ? (
            <span className={styles.numbers}>
              {numbers.gone ? null : (
                <>
                  <b>
                    {numbers.after == null ? numbers.before : `${numbers.before} → ${numbers.after}`}
                  </b>{' '}
                </>
              )}
              {numbers.unit}
            </span>
          ) : null}
        </div>
        <details className={styles.change}>
          <summary>Show the change</summary>
          {fix.placeInCode ? <code className={styles.place}>{fix.placeInCode}</code> : null}
          <FixChange title={title} change={fix.change} kind={s?.kind} />
        </details>
      </div>
      {mayChange && !locked ? (
        <IconButton
          icon="x"
          label={`Remove from plan: ${title}`}
          disabled={remove.isPending}
          onClick={() => (live ? setAsking(true) : drop())}
        />
      ) : null}
      <ConfirmDialog
        open={asking}
        title="Stop checking this fix?"
        text="It leaves the plan. Your code does not change."
        confirmLabel="Remove from plan"
        cancelLabel="Keep"
        loading={remove.isPending}
        onCancel={() => setAsking(false)}
        onConfirm={drop}
      />
      {fix.step === 'TESTING' && fix.runningVerificationId ? (
        <TestProgress id={fix.runningVerificationId} />
      ) : null}
      {children}
    </li>
  );
}

/** A fix whose test did not start by itself or has failed. */
function StartTest({ projectId, fix }: { projectId: number; fix: PlannedFix }) {
  const s = fix.suggestion;
  const test = useTestFix();
  const noCopy = useProject(projectId).data?.hasSnapshot === false;
  if (!s) return null;
  // Said once above the list, not on every fix.
  if (noCopy) return null;
  return (
    <Button loading={test.isPending} onClick={() => test.mutate(s.id)}>
      {s.lastVerificationId ? 'Test again' : 'Test first'}
    </Button>
  );
}

/** The result of the test in every step of the plan; the step itself is the heading above. */
function FixChip({ fix }: { fix: PlannedFix }) {
  const s = fix.suggestion;
  if (fix.step === 'CHECK_LIVE')
    return fix.live === 'NO_CHANGE' ? (
      <Chip label="No effect yet" tone="warning" icon="triangle-alert" />
    ) : (
      <Chip label="Needs requests" tone="neutral" icon="clock" />
    );
  if (fix.step === 'TESTING') return <Chip label="Testing" tone="info" icon="loader-circle" />;
  if (fix.step === 'TEST')
    return s?.lastVerificationId ? (
      <Chip label="Test failed" tone="danger" icon="circle-x" />
    ) : (
      <Chip label="Not tested" tone="neutral" icon="circle" />
    );
  if (fix.step === 'REJECTED') return <Chip label="Rejected" tone="neutral" icon="minus" />;
  if (s?.verdict === 'IMPROVES')
    return <Chip label={`Test: ${s.speedup?.toFixed(1)}× faster`} tone="success" icon="circle-check" />;
  if (s?.verdict)
    return (
      <Chip
        label={s.verdict === 'DEGRADES' ? 'Test: slower' : 'Test: no clear gain'}
        tone="warning"
        icon="circle-minus"
      />
    );
  return <Chip label="Can't be tested" tone="neutral" icon="monitor" />;
}
