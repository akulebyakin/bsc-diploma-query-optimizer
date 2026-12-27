import { useState } from 'react';
import { useClearWontFix } from '@/entities/problem';
import { can, useCurrentUser } from '@/entities/session';
import type { ProblemDetail } from '@/shared/api';
import { C, S } from '@/shared/config/messages';
import { formatDate } from '@/shared/lib/format';
import { Button, ConfirmDialog, toast } from '@/shared/ui';
import { errorText } from '../model/error-text';
import styles from './WontFixNote.module.css';

/** Why, by whom and when the problem was marked; a tech lead can take the mark back (ADR 0099). */
export function WontFixNote({ problem }: { problem: ProblemDetail }) {
  const user = useCurrentUser();
  const clear = useClearWontFix(problem.id);
  const [asking, setAsking] = useState(false);
  const { wontFix } = problem;
  if (!wontFix) return null;

  async function send() {
    try {
      await clear.mutateAsync(undefined);
      toast.success(S.S12);
    } catch (error) {
      toast.error(errorText(error));
    }
  }

  return (
    <section className={styles.note} aria-label="Won't fix">
      <div className={styles.text}>
        <q>{wontFix.reason}</q>
        <span className={styles.who}>
          {[wontFix.markedBy, formatDate(wontFix.markedAt)].filter(Boolean).join(' · ')}
        </span>
      </div>
      {can(user, 'decide') ? <Button onClick={() => setAsking(true)}>Reopen</Button> : null}
      <ConfirmDialog
        open={asking}
        title="Reopen this problem?"
        text={C.C08.text}
        confirmLabel={C.C08.confirm}
        cancelLabel={C.C08.cancel}
        loading={clear.isPending}
        onCancel={() => setAsking(false)}
        onConfirm={() => void send()}
      />
    </section>
  );
}
