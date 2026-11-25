import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { can, useCurrentUser } from '@/entities/session';
import { useCancelVerification, verificationKeys } from '@/entities/verification';
import { isApiError, type Verification } from '@/shared/api';
import { C, ERR } from '@/shared/config/messages';
import { Button, ConfirmDialog, toast } from '@/shared/ui';

/**
 * "Cancel verification" with confirmation C-03; shown only while the job is queued (ADR 0021) and only to roles
 * that may cancel this one (3.3). If the job starts meanwhile, the server answers 409 and the progress is reloaded.
 */
export function CancelVerificationButton({ verification }: { verification: Verification }) {
  const user = useCurrentUser();
  const client = useQueryClient();
  const cancel = useCancelVerification(verification.id);
  const [open, setOpen] = useState(false);
  if (verification.status !== 'QUEUED') return null;
  if (!can(user, 'cancelVerification', { requestedBy: verification.requestedBy ?? null })) return null;
  return (
    <>
      <Button onClick={() => setOpen(true)}>Cancel verification</Button>
      <ConfirmDialog
        open={open}
        title="Cancel this verification?"
        text={C.C03.text}
        confirmLabel={C.C03.confirm}
        cancelLabel={C.C03.cancel}
        danger
        loading={cancel.isPending}
        onCancel={() => setOpen(false)}
        onConfirm={() =>
          cancel.mutate(undefined, {
            onSettled: () => setOpen(false),
            onError: (error) => {
              if (isApiError(error) && error.code === 'VERIFICATION_NOT_CANCELLABLE') {
                toast.error(ERR.ERR_NOT_CANCELLABLE);
                void client.invalidateQueries({ queryKey: verificationKeys.one(verification.id) });
              }
            },
          })
        }
      />
    </>
  );
}
