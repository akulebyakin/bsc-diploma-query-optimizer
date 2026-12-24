import { useState } from 'react';
import { useAddMember } from '@/entities/project';
import { isApiError } from '@/shared/api';
import { ERR, S, V } from '@/shared/config/messages';
import { emailField } from '@/shared/lib/validation';
import { Button, Dialog, TextField, toast } from '@/shared/ui';

function message(error: unknown): string {
  if (!isApiError(error)) return ERR.ERR19('not available');
  if (error.status === 422) return V.V17;
  if (error.status === 403) return ERR.ERR17;
  return error.status === 0 ? ERR.ERR13 : ERR.ERR19(error.problem.reference ?? 'not available');
}

/** SCR-17 "Add member": the e-mail of an existing account (ADR 0073). */
export function AddMemberDialog({
  projectId,
  open,
  onClose,
}: {
  projectId: number;
  open: boolean;
  onClose: () => void;
}) {
  const add = useAddMember(projectId);
  const [email, setEmail] = useState('');
  const [error, setError] = useState<string | undefined>();
  const close = () => {
    setEmail('');
    setError(undefined);
    add.reset();
    onClose();
  };
  return (
    <Dialog
      open={open}
      title="Add member"
      onClose={close}
      footer={
        <>
          <Button onClick={close}>Cancel</Button>
          <Button variant="primary" type="submit" form="add-member" loading={add.isPending}>
            Add member
          </Button>
        </>
      }
    >
      <form
        id="add-member"
        noValidate
        onSubmit={(e) => {
          e.preventDefault();
          const checked = emailField(V.V01_USER).safeParse(email.trim());
          if (!checked.success) {
            setError(checked.error.issues[0]?.message);
            return;
          }
          add.mutate(checked.data, {
            onSuccess: () => {
              toast.success(S.S06);
              close();
            },
            onError: (err) => setError(message(err)),
          });
        }}
      >
        <TextField
          label="E-mail"
          type="email"
          autoComplete="off"
          value={email}
          error={error}
          onChange={(e) => setEmail(e.target.value)}
        />
      </form>
    </Dialog>
  );
}
