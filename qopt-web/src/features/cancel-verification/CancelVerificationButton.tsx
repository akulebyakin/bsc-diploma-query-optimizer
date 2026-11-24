import { useState } from 'react';
import { can, useCurrentUser } from '@/entities/session';
import { useCancelVerification } from '@/entities/verification';
import type { Verification } from '@/shared/api';
import { C } from '@/shared/config/messages';
import { Button, ConfirmDialog } from '@/shared/ui';

/** "Cancel verification" with confirmation C-03; shown only to roles that may cancel this one (3.3). */
export function CancelVerificationButton({ verification }: { verification: Verification }) {
  const user = useCurrentUser();
  const cancel = useCancelVerification(verification.id);
  const [open, setOpen] = useState(false);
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
        onConfirm={() => cancel.mutate(undefined, { onSettled: () => setOpen(false) })}
      />
    </>
  );
}
