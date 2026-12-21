import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect, useRef, useState } from 'react';
import { useForm } from 'react-hook-form';
import { can, useCurrentUser } from '@/entities/session';
import { SuggestionStatusChip, useDecide } from '@/entities/suggestion';
import { isApiError, type Suggestion, type Verdict } from '@/shared/api';
import { C, ERR, I, S } from '@/shared/config/messages';
import { formatDateTime, formatTime } from '@/shared/lib/format';
import { Banner, Button, ConfirmDialog, Dialog, InfoTip, TextArea, toast, ActionBar } from '@/shared/ui';
import { acceptSchema, rejectSchema } from '../model/schema';
import styles from './DecisionPanel.module.css';

const verbs: Record<string, string> = {
  UNVERIFIED: 'Created',
  VERIFIED: 'Tested',
  ACCEPTED: 'Accepted',
  REJECTED: 'Rejected',
};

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

/** Decision part of the SCR-09 summary column (SC3): tech leads act, other roles see status and history. */
export function DecisionPanel({ suggestion, verdict }: { suggestion: Suggestion; verdict: Verdict }) {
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

  return (
    <section className={styles.panel} aria-labelledby="decision-title">
      <span className={styles.titleRow}>
        <h2 id="decision-title" ref={title} tabIndex={-1} className={styles.title}>
          Decision
        </h2>
        {mayDecide && !decided && acceptBlocked ? <InfoTip>{I.I08}</InfoTip> : null}
      </span>
      {/* The verdict stands in the summary strip above; here only the state of the decision. */}
      <span className={styles.chips}>
        <SuggestionStatusChip status={suggestion.status} />
      </span>
      {conflict ? <Banner tone="error">{conflict}</Banner> : null}
      {mayDecide ? (
        decided ? (
          <Button onClick={() => setDialog('reopen')}>Reopen decision</Button>
        ) : (
          <>
            <ActionBar className={styles.buttons}>
              <Button
                variant="primary"
                disabled={acceptBlocked}
                aria-describedby={acceptBlocked ? 'i08' : undefined}
                onClick={() => setDialog('accept')}
              >
                Accept
              </Button>
              <Button onClick={() => setDialog('reject')}>Reject</Button>
            </ActionBar>
            {acceptBlocked ? (
              <span id="i08" className="visually-hidden">
                {I.I08}
              </span>
            ) : null}
          </>
        )
      ) : null}
      <h3 className={styles.historyTitle}>History</h3>
      <ol className={styles.history} aria-label="History">
        {[...suggestion.history].reverse().map((h, i) => (
          <li key={`${h.changedAt}-${i}`}>
            <span>
              {verbs[h.newStatus] ?? h.newStatus} by {h.changedBy ?? 'the platform'},{' '}
              {formatDateTime(h.changedAt)}
            </span>
            {h.reason ? <q className={styles.reason}>{h.reason}</q> : null}
          </li>
        ))}
      </ol>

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
