import { zodResolver } from '@hookform/resolvers/zod';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { useMarkWontFix } from '@/entities/problem';
import { can, useCurrentUser } from '@/entities/session';
import type { ProblemDetail } from '@/shared/api';
import { S } from '@/shared/config/messages';
import { Button, Dialog, TextArea, toast } from '@/shared/ui';
import { errorText } from '../model/error-text';
import { wontFixSchema } from '../model/schema';

/** "Won't fix" of an open problem, for a tech lead: asks for the reason (ADR 0099). */
export function WontFixButton({ problem }: { problem: ProblemDetail }) {
  const user = useCurrentUser();
  const mark = useMarkWontFix(problem.id);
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
      await mark.mutateAsync({ reason });
      toast.success(S.S11);
    } catch (error) {
      toast.error(errorText(error));
    }
  }

  return (
    <>
      <Button onClick={() => setAsking(true)}>Won&apos;t fix</Button>
      <Dialog
        open={asking}
        title="Leave this problem as it is?"
        onClose={() => setAsking(false)}
        footer={
          <>
            <Button onClick={() => setAsking(false)}>Cancel</Button>
            <Button variant="primary" type="submit" form="wont-fix-form" loading={mark.isPending}>
              Won&apos;t fix
            </Button>
          </>
        }
      >
        <form id="wont-fix-form" noValidate onSubmit={(e) => void form.handleSubmit(send)(e)}>
          <TextArea
            label="Reason"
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
