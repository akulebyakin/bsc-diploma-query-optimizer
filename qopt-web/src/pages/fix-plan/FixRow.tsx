import { useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import { TestProgress, useRemovePlannedFix } from '@/entities/fix-plan';
import { can, useCurrentUser } from '@/entities/session';
import type { PlannedFix } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';
import { Button, ButtonLink, Chip, CodeLine, ConfirmDialog, IconButton } from '@/shared/ui';
import { effect } from './model';
import styles from './FixPlanPage.module.css';

/** One fix: what it changes, the number it is about, and where it stands. */
export function FixRow({
  projectId,
  fix,
  chosen,
  onChoose,
  showCode,
  locked,
  onRemoved,
  waiting,
  children,
}: {
  projectId: number;
  fix: PlannedFix;
  chosen?: boolean;
  onChoose?: () => void;
  showCode?: boolean;
  /** In an open pull request: the fix leaves the plan only with it. */
  locked?: boolean;
  onRemoved?: (fix: PlannedFix) => void;
  /** Merged, but the application has not started again. */
  waiting?: boolean;
  children?: ReactNode;
}) {
  const s = fix.suggestion;
  const user = useCurrentUser();
  const remove = useRemovePlannedFix(projectId);
  const [asking, setAsking] = useState(false);
  const live = fix.step === 'CHECK_LIVE';
  const drop = () => remove.mutate(fix.id, { onSuccess: () => onRemoved?.(fix) });
  const test = fix.runningVerificationId ?? s?.lastVerificationId;
  const numbers = effect(fix);
  return (
    <li className={cx(styles.fix, children || fix.step === 'TESTING' ? styles.tall : null, onChoose && !chosen && styles.off)}>
      {onChoose ? (
        <label className={styles.tick}>
          <input type="checkbox" checked={chosen} onChange={onChoose} aria-label={`Select: ${fix.title}`} />
        </label>
      ) : null}
      <div className={styles.fixText}>
        <Link
          to={test ? paths.verification(projectId, test) : paths.problem(projectId, fix.problemId)}
          className={styles.fixTitle}
        >
          {fix.title}
        </Link>
        {!showCode ? null : (
          <CodeLine code={fix.change} copyLabel={`Copy the fix: ${fix.title}`} />
        )}
        <span className={styles.problem}>
          {'Problem: '}
          <Link to={paths.problem(projectId, fix.problemId)}>{fix.problemTitle}</Link>
        </span>
      </div>
      <div className={styles.fixState}>
        {numbers ? (
          <span className={styles.numbers}>
            <b>{numbers.after == null ? numbers.before : `${numbers.before} → ${numbers.after}`}</b>{' '}
            {numbers.unit}
          </span>
        ) : null}
        {waiting ? <Chip label="Not running yet" tone="neutral" icon="circle" /> : <FixChip fix={fix} />}
        {showCode ? <Button>Not in the code yet</Button> : null}
        {fix.step === 'NO_EFFECT' ? (
          <ButtonLink to={paths.problem(projectId, fix.problemId)}>Choose another fix</ButtonLink>
        ) : null}
        {can(user, 'verify') && !locked ? (
          <IconButton
            icon="x"
            label={`Remove from plan: ${fix.title}`}
            disabled={remove.isPending}
            onClick={() => (live ? setAsking(true) : drop())}
          />
        ) : null}
        <ConfirmDialog
          open={asking}
          title="Stop checking this fix?"
          text="It leaves the plan and is no longer checked. Your code does not change: a fix that is in the code stays there."
          confirmLabel="Remove from plan"
          cancelLabel="Keep"
          loading={remove.isPending}
          onCancel={() => setAsking(false)}
          onConfirm={drop}
        />
      </div>
      {fix.step === 'TESTING' ? <TestProgress /> : null}
      {children}
    </li>
  );
}

/** The result of the test in every step of the plan; the step itself is the heading above. */
function FixChip({ fix }: { fix: PlannedFix }) {
  const s = fix.suggestion;
  if (fix.step === 'CHECK_LIVE')
    return fix.live === 'NO_CHANGE' ? (
      <Chip label="No effect yet" tone="warning" icon="triangle-alert" />
    ) : (
      <Chip label="Checking live" tone="info" icon="loader-circle" />
    );
  if (fix.step === 'TESTING') return <Chip label="Testing" tone="info" icon="loader-circle" />;
  if (fix.step === 'TEST')
    return s?.lastVerificationId ? (
      <Chip label="Test failed" tone="danger" icon="circle-x" />
    ) : (
      <Chip label="Next in line" tone="neutral" icon="circle" />
    );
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
  return <Chip label="No test, checked live" tone="neutral" icon="monitor" />;
}
