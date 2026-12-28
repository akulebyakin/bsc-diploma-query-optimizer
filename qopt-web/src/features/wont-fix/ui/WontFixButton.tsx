import { zodResolver } from '@hookform/resolvers/zod';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { useFixPlan, useRemovePlannedFix } from '@/entities/fix-plan';
import { useMarkWontFix } from '@/entities/problem';
import { can, useCurrentUser } from '@/entities/session';
import type { ProblemDetail } from '@/shared/api';
import { S } from '@/shared/config/messages';
import { Button, Dialog, TextArea, toast } from '@/shared/ui';
import { errorText } from '../model/error-text';
import { wontFixSchema } from '../model/schema';
import styles from './WontFixButton.module.css';

/** "Won't fix" of an open problem, for a tech lead: asks for the reason (ADR 0099). */
export function WontFixButton({
  problem,
  projectId,
  className,
  variant = 'secondary',
}: {
  problem: ProblemDetail;
  projectId: number;
  className?: string;
  variant?: 'ghost' | 'secondary';
}) {
  const user = useCurrentUser();
  const mark = useMarkWontFix(problem.id);
  const plan = useFixPlan(projectId);
  const remove = useRemovePlannedFix(projectId);
  const planned = plan.data?.fixes.filter((f) => f.problemId === problem.id) ?? [];
  const [asking, setAsking] = useState(false);
  const form = useForm({
    resolver: zodResolver(wontFixSchema),
    mode: 'onTouched',
    defaultValues: { reason: '' },
  });
  const length = form.watch('reason').length;
  if (problem.status !== 'OPEN' || !can(user, 'decide')) return null;

  // The button leaves with the status, so the result is awaited here and not in callbacks of the mutation.
  async function send({ reason }: { reason: string }) {
    try {
      for (const f of planned) await remove.mutateAsync(f.id);
      await mark.mutateAsync({ reason });
      toast.success(S.S11);
    } catch (error) {
      toast.error(errorText(error));
    }
  }

  return (
    <>
      <Button variant={variant} className={className} onClick={() => setAsking(true)}>
        Reject
      </Button>
      <Dialog
        open={asking}
        title="Reject this problem?"
        onClose={() => setAsking(false)}
        footer={
          <>
            <Button onClick={() => setAsking(false)}>Cancel</Button>
            <Button variant="primary" type="submit" form="wont-fix-form" loading={mark.isPending}>
              Reject
            </Button>
          </>
        }
      >
        <form id="wont-fix-form" noValidate onSubmit={(e) => void form.handleSubmit(send)(e)}>
          {planned.length > 0 ? <p className={styles.note}>Its fix leaves the plan too.</p> : null}
          <TextArea
            label="Reason"
            hint="You can bring the problem back from the Rejected tab."
            counterMax={500}
            counterValue={length}
            error={form.formState.errors.reason?.message}
            {...form.register('reason')}
          />
        </form>
      </Dialog>
    </>
  );
}
