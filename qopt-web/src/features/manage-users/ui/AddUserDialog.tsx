import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { roleNames } from '@/entities/session';
import { useAddUser } from '@/entities/user';
import { isApiError, type Role } from '@/shared/api';
import { ERR } from '@/shared/config/messages';
import { Button, Checkbox, Dialog, TextField, toast } from '@/shared/ui';
import { addUserSchema, type AddUserValues } from '../model/schema';
import styles from './AddUserDialog.module.css';

const roles: Role[] = ['DEVELOPER', 'TECH_LEAD', 'DBA', 'ADMINISTRATOR'];

/** SCR-13 "Add user" dialog. The temporary password goes to the server once and is never kept by the client. */
export function AddUserDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  const add = useAddUser();
  const {
    register,
    handleSubmit,
    reset,
    setError,
    formState: { errors },
  } = useForm<AddUserValues>({
    resolver: zodResolver(addUserSchema),
    mode: 'onTouched',
    defaultValues: { email: '', fullName: '', roles: [], temporaryPassword: '' },
  });
  const close = () => {
    reset();
    onClose();
  };
  return (
    <Dialog
      open={open}
      title="Add user"
      onClose={close}
      footer={
        <>
          <Button onClick={close}>Cancel</Button>
          <Button variant="primary" type="submit" form="add-user" loading={add.isPending}>
            Add user
          </Button>
        </>
      }
    >
      <form
        id="add-user"
        className={styles.form}
        noValidate
        onSubmit={(e) =>
          void handleSubmit((values) =>
            add.mutate(values, {
              onSuccess: () => {
                toast.success('User added.');
                close();
              },
              onError: (error) => {
                if (isApiError(error) && error.code === 'EMAIL_TAKEN')
                  setError('email', { message: ERR.ERR16 }, { shouldFocus: true });
                else
                  toast.error(
                    isApiError(error) && error.status === 0 ? ERR.ERR13 : ERR.ERR19('not available'),
                  );
              },
            }),
          )(e)
        }
      >
        <TextField
          label="E-mail address"
          type="email"
          autoComplete="off"
          error={errors.email?.message}
          {...register('email')}
        />
        <TextField
          label="Full name"
          autoComplete="off"
          error={errors.fullName?.message}
          {...register('fullName')}
        />
        <fieldset className={styles.roles} aria-describedby={errors.roles ? 'roles-error' : undefined}>
          <legend>Roles</legend>
          {roles.map((r) => (
            <Checkbox key={r} label={roleNames[r]} value={r} {...register('roles')} />
          ))}
          {errors.roles ? (
            <p id="roles-error" className={styles.error}>
              {errors.roles.message}
            </p>
          ) : null}
        </fieldset>
        <TextField
          label="Temporary password"
          type="password"
          autoComplete="new-password"
          revealable
          hint="The user changes it at the first sign-in."
          error={errors.temporaryPassword?.message}
          {...register('temporaryPassword')}
        />
      </form>
    </Dialog>
  );
}
