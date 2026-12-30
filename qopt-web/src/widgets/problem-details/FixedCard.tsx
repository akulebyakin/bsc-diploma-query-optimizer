import { useState } from 'react';
import { effect, shortTitle, useUndoCodeChanged } from '@/entities/fix-plan';
import { can, useCurrentUser } from '@/entities/session';
import type { PlannedFix } from '@/shared/api';
import { formatDate, formatDateTime } from '@/shared/lib/format';
import { Button, CodeLine, ConfirmDialog, Icon } from '@/shared/ui';
import styles from './FixChooser.module.css';

/**
 * What solved the problem, by how much, who changed the code, and the way back (ADR 0107); or that the running
 * application lost the fix (ADR 0114).
 */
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
  const back = Boolean(f.lostAt);
  const at = f.fixedAt ?? f.codeChangedAt;
  return (
    <section className={styles.block}>
      <div className={styles.fixed} data-back={back || undefined}>
        <Heading>
          <Icon name={back ? 'triangle-alert' : 'circle-check'} />
          {back ? 'The problem is back' : 'Fixed'}
        </Heading>
        {numbers?.gone && !back ? <p>{numbers.unit}</p> : null}
        {numbers?.after == null || (numbers.gone && !back) ? null : (
          <dl className={styles.bars}>
            <Bar label="Before" value={numbers.before} width={numbers.bars.before} />
            <Bar label="After the fix" value={numbers.after} width={numbers.bars.after} good />
            {numbers.now == null ? null : <Bar label="Now" value={numbers.now} width={numbers.bars.now} />}
            <div>
              <dt />
              <dd>{numbers.gone ? 'queries per request' : numbers.unit}</dd>
            </div>
          </dl>
        )}
        {f.lostAt ? <p>The fix has no effect since the restart on {formatDateTime(f.lostAt)}.</p> : null}
        <div className={styles.how}>
          <b>{shortTitle(f.title)}</b>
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
          back ? (
            <div>
              <Button variant="primary" onClick={() => setAsking(true)}>
                Back to the plan
              </Button>
            </div>
          ) : (
            <button type="button" className={styles.undo} onClick={() => setAsking(true)}>
              Not fixed? Back to the plan
            </button>
          )
        ) : null}
      </div>
      <ConfirmDialog
        open={asking}
        title="Back to the plan?"
        text="The fix returns to Change the code. Your code does not change."
        confirmLabel="Back to the plan"
        cancelLabel={back ? 'Cancel' : 'Keep as fixed'}
        loading={undo.isPending}
        onCancel={() => setAsking(false)}
        onConfirm={() => undo.mutate(f.id, { onSuccess: () => setAsking(false) })}
      />
    </section>
  );
}

function Bar({ label, value, width, good }: { label: string; value: string; width: number; good?: boolean }) {
  return (
    <div>
      <dt>{label}</dt>
      <dd>
        <span style={{ width: `${width}%` }} data-good={good} />
        <b>{value}</b>
      </dd>
    </div>
  );
}
