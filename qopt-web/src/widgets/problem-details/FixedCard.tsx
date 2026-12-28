import { useState } from 'react';
import { effect, useUndoCodeChanged } from '@/entities/fix-plan';
import { can, useCurrentUser } from '@/entities/session';
import type { PlannedFix } from '@/shared/api';
import { formatDate } from '@/shared/lib/format';
import { Button, CodeLine, ConfirmDialog, Icon } from '@/shared/ui';
import styles from './FixChooser.module.css';

/** What solved the problem, by how much, who changed the code, and the way back (ADR 0107). */
export function FixedCard({
  fix: f,
  projectId,
  level,
}: {
  fix: PlannedFix;
  projectId: number;
  level: 2 | 3;
}) {
  const [asking, setAsking] = useState(false);
  const undo = useUndoCodeChanged(projectId);
  const user = useCurrentUser();
  const Heading = level === 2 ? 'h2' : 'h3';
  const numbers = effect(f);
  const at = f.fixedAt ?? f.codeChangedAt;
  return (
    <section className={styles.block}>
      <div className={styles.fixed}>
        <Heading>
          <Icon name="circle-check" />
          Fixed
        </Heading>
        {numbers?.after == null ? null : (
          <p className={styles.big}>
            <s>{numbers.before}</s> <span aria-hidden="true">→</span> <b>{numbers.after}</b>{' '}
            <span>{numbers.unit}</span>
          </p>
        )}
        <div className={styles.how}>
          <b>{f.title}</b>
          <CodeLine code={f.change} copyLabel={`Copy the fix: ${f.title}`} />
          <span className={styles.when}>
            {f.mergedPullRequest ? (
              <a href={f.mergedPullRequest.url} target="_blank" rel="noreferrer">
                Pull request #{f.mergedPullRequest.number} <Icon name="external-link" />
              </a>
            ) : f.codeChangedBy ? (
              `Changed by ${f.codeChangedBy}`
            ) : null}
            {at ? <span>{formatDate(at)}</span> : null}
          </span>
        </div>
        {can(user, 'verify') ? (
          <div>
            <Button onClick={() => setAsking(true)}>Back to the plan</Button>
          </div>
        ) : null}
      </div>
      <ConfirmDialog
        open={asking}
        title="Back to the plan?"
        text="The fix returns to Change the code. Your code does not change."
        confirmLabel="Back to the plan"
        cancelLabel="Keep as fixed"
        loading={undo.isPending}
        onCancel={() => setAsking(false)}
        onConfirm={() => undo.mutate(f.id, { onSuccess: () => setAsking(false) })}
      />
    </section>
  );
}
