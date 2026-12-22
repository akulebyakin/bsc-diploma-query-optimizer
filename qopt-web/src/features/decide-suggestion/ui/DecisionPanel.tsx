import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { useForm } from 'react-hook-form';
import { can, useCurrentUser } from '@/entities/session';
import { SuggestionStatusChip, useDecide, verdicts, verdictSentence } from '@/entities/suggestion';
import { isApiError, type Suggestion, type Verdict } from '@/shared/api';
import { C, ERR, I, S } from '@/shared/config/messages';
import { formatDate, formatShare, formatTime } from '@/shared/lib/format';
import { Banner, Button, ConfirmDialog, Dialog, InfoTip, TextArea, toast } from '@/shared/ui';
import { acceptSchema, rejectSchema } from '../model/schema';
import styles from './DecisionPanel.module.css';

function conflictText(error: unknown): string | null {
  if (!isApiError(error) || error.code !== 'DECISION_CONFLICT') return null;
  const status = error.problem.currentStatus;
  const verb = status === 'REJECTED' ? 'rejected' : 'accepted';
  return ERR.ERR09(
    verb,
    error.problem.decidedBy ?? 'another user',
    formatTime(error.problem.decidedAt ?? new Date().toISOString()),
  );
}

interface DecisionPanelProps {
  suggestion: Suggestion;
  verdict: Verdict;
  baselineCv: number;
  cvLimit: number;
  /** The step the verdict asks for instead of accepting ("Verify again with more runs"); open to every role. */
  action?: ReactNode;
}

/**
 * Decision bar of SCR-09 (SC3, ADR 0069): one line that asks for the decision, says why there is none to make, or states
 * the one made; tech leads get the buttons. The history is a section of the evidence.
 */
export function DecisionPanel({ suggestion, verdict, baselineCv, cvLimit, action }: DecisionPanelProps) {
  const user = useCurrentUser();
  const decide = useDecide(suggestion.id);
  const [dialog, setDialog] = useState<'accept' | 'reject' | 'reopen' | null>(null);
  const [conflict, setConflict] = useState<string | null>(null);
  const mayDecide = can(user, 'decide');
  const decided = suggestion.status === 'ACCEPTED' || suggestion.status === 'REJECTED';
  const acceptBlocked = verdict !== 'IMPROVES';
  // After a decision the button that opened the dialog is replaced; focus would fall back to the page body.
  const title = useRef<HTMLHeadingElement>(null);
  // Status when this user sent a decision, until the panel shows the new status.
  const decidedFrom = useRef<string | null>(null);
  useEffect(() => {
    if (decidedFrom.current === null || dialog) return;
    const active = document.activeElement;
    if (!active || active === document.body) title.current?.focus();
    if (suggestion.status !== decidedFrom.current || conflict) decidedFrom.current = null;
  }, [suggestion.status, conflict, dialog]);

  const accept = useForm({
    resolver: zodResolver(acceptSchema),
    mode: 'onTouched',
    defaultValues: { note: '' },
  });
  const reject = useForm({
    resolver: zodResolver(rejectSchema),
    mode: 'onTouched',
    defaultValues: { reason: '' },
  });
  const noteLength = accept.watch('note').length;
  const reasonLength = reject.watch('reason').length;

  function send(decision: 'ACCEPT' | 'REJECT' | 'REOPEN', reason: string | undefined, success?: string) {
    setConflict(null);
    decide.mutate(
      { decision, expectedStatus: suggestion.status, ...(reason ? { reason } : {}) },
      {
        onSuccess: () => {
          decidedFrom.current = suggestion.status;
          setDialog(null);
          accept.reset();
          reject.reset();
          if (success) toast.success(success);
        },
        onError: (error) => {
          const text = conflictText(error);
          if (text) {
            decidedFrom.current = suggestion.status;
            setDialog(null);
            setConflict(text);
          } else if (isApiError(error) && error.status === 403) {
            setDialog(null);
            setConflict(ERR.ERR17);
          } else {
            toast.error(
              isApiError(error) && error.status === 0
                ? ERR.ERR13
                : ERR.ERR19(
                    isApiError(error) ? (error.problem.reference ?? 'not available') : 'not available',
                  ),
            );
          }
        },
      },
    );
  }

  // The history is oldest first; its last entry made the current status.
  const last = suggestion.history.at(-1);
  const line = decided ? (
    <SuggestionStatusChip status={suggestion.status} />
  ) : acceptBlocked ? (
    verdictSentence(verdict, baselineCv, cvLimit)
  ) : mayDecide ? (
    'Accept this fix?'
  ) : (
    verdicts[verdict].next
  );
  const variedTooMuch = verdict === 'INCONCLUSIVE' && baselineCv > cvLimit;

  return (
    <section className={styles.panel} aria-label="Decision">
      {conflict ? <Banner tone="error">{conflict}</Banner> : null}
      <div className={styles.bar}>
        <div className={styles.text}>
          <h2 ref={title} tabIndex={-1} className={styles.title}>
            {line}
          </h2>
          {decided && last ? (
            <>
              <span>
                {last.changedBy ?? 'The platform'} · {formatDate(last.changedAt)}
              </span>
              {last.reason ? <q className={styles.muted}>{last.reason}</q> : null}
            </>
          ) : null}
          {!decided && variedTooMuch ? (
            <span className={styles.muted}>
              {formatShare(baselineCv)}, limit {formatShare(cvLimit)}
            </span>
          ) : null}
          {!decided && acceptBlocked && !action ? (
            <span className={styles.muted}>{verdicts[verdict].next}</span>
          ) : null}
          {mayDecide && !decided && acceptBlocked ? <InfoTip>{I.I08}</InfoTip> : null}
        </div>
        {mayDecide || (action && !decided) ? (
          <div className={styles.buttons}>
            {mayDecide && decided ? <Button onClick={() => setDialog('reopen')}>Reopen</Button> : null}
            {mayDecide && !decided ? <Button onClick={() => setDialog('reject')}>Reject</Button> : null}
            {mayDecide && !decided && !acceptBlocked ? (
              <Button variant="primary" onClick={() => setDialog('accept')}>
                Accept
              </Button>
            ) : null}
            {decided ? null : action}
          </div>
        ) : null}
      </div>

      <Dialog
        open={dialog === 'accept'}
        title="Accept this suggestion?"
        onClose={() => setDialog(null)}
        footer={
          <>
            <Button onClick={() => setDialog(null)}>Cancel</Button>
            <Button variant="primary" type="submit" form="accept-form" loading={decide.isPending}>
              Accept
            </Button>
          </>
        }
      >
        <form
          id="accept-form"
          noValidate
          onSubmit={(e) => void accept.handleSubmit((v) => send('ACCEPT', v.note || undefined, S.S04))(e)}
        >
          <TextArea
            label="Note (optional)"
            counterMax={500}
            counterValue={noteLength}
            error={accept.formState.errors.note?.message}
            {...accept.register('note')}
          />
        </form>
      </Dialog>

      <Dialog
        open={dialog === 'reject'}
        title="Reject this suggestion?"
        onClose={() => setDialog(null)}
        footer={
          <>
            <Button onClick={() => setDialog(null)}>Cancel</Button>
            <Button variant="danger" type="submit" form="reject-form" loading={decide.isPending}>
              Reject
            </Button>
          </>
        }
      >
        <form
          id="reject-form"
          noValidate
          onSubmit={(e) => void reject.handleSubmit((v) => send('REJECT', v.reason, S.S05))(e)}
        >
          <TextArea
            label="Reason"
            counterMax={500}
            counterValue={reasonLength}
            error={reject.formState.errors.reason?.message}
            {...reject.register('reason')}
          />
        </form>
      </Dialog>

      <ConfirmDialog
        open={dialog === 'reopen'}
        title="Reopen the decision?"
        text={C.C04.text}
        confirmLabel={C.C04.confirm}
        cancelLabel={C.C04.cancel}
        loading={decide.isPending}
        onCancel={() => setDialog(null)}
        onConfirm={() => send('REOPEN', undefined)}
      />
    </section>
  );
}
