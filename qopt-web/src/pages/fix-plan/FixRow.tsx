import { useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import { useRemovePlannedFix } from '@/entities/fix-plan';
import { can, useCurrentUser } from '@/entities/session';
import { SuggestionStatusChip, VerdictChip } from '@/entities/suggestion';
import type { PlannedFix } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';
import { Button, Chip, CodeLine, ConfirmDialog, IconButton } from '@/shared/ui';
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
    <li className={cx(styles.fix, children ? styles.tall : null, onChoose && !chosen && styles.off)}>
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
        {fix.placeInCode ? <code>{fix.placeInCode}</code> : null}
        {fix.placeInCode && !showCode ? null : (
          <CodeLine code={fix.change} copyLabel={`Copy the fix: ${fix.title}`} />
        )}
        {s ? <span className={styles.problem}>{fix.problemTitle}</span> : null}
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
      {children}
    </li>
  );
}

function FixChip({ fix }: { fix: PlannedFix }) {
  const s = fix.suggestion;
  switch (fix.step) {
    case 'TEST':
      return s?.lastVerificationId ? (
        <Chip label="Test failed" tone="danger" icon="circle-x" />
      ) : (
        <Chip label="Not tested yet" tone="neutral" icon="circle" />
      );
    case 'TESTING':
      return <Chip label="Testing" tone="info" icon="loader-circle" />;
    case 'CANNOT_TEST':
      return <Chip label="Cannot be tested" tone="neutral" icon="circle-minus" />;
    case 'ACCEPT':
      return s?.speedup ? (
        <Chip
          label={`${s.speedup.toFixed(s.speedup < 1.1 ? 2 : 1)}× faster`}
          tone="success"
          icon="circle-check"
        />
      ) : (
        <VerdictChip verdict="IMPROVES" />
      );
    case 'NO_EFFECT':
      return s?.verdict ? <VerdictChip verdict={s.verdict} /> : null;
    case 'CHECK_LIVE':
      return fix.live === 'NO_CHANGE' ? (
        <Chip label="No effect yet" tone="warning" icon="triangle-alert" />
      ) : (
        <Chip label="Checking live" tone="info" icon="loader-circle" />
      );
    case 'DONE':
      return (
        <Chip
          label={fix.live === 'WORKS' ? 'Works live' : 'In the code'}
          tone="success"
          icon="circle-check"
        />
      );
    default:
      return s ? <SuggestionStatusChip status={s.status} /> : null;
  }
}
