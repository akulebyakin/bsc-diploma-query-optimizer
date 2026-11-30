import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { roleNames } from '@/entities/session';
import { useSetUserRoles } from '@/entities/user';
import { isApiError, type Role, type User } from '@/shared/api';
import { ERR, I } from '@/shared/config/messages';
import { Button, Checkbox, Dialog, toast } from '@/shared/ui';
import { changeRolesSchema, type ChangeRolesValues } from '../model/schema';
import styles from './AddUserDialog.module.css';

const roles: Role[] = ['DEVELOPER', 'TECH_LEAD', 'DBA', 'ADMINISTRATOR'];

/**
 * SCR-13 "Change roles" (ADR 0038): the roles of an existing user, preselected. The server ends the user's sessions
 * when the roles change (I-14); the own account keeps ADMINISTRATOR (I-13). Mount it with `key={user.id}` so that
 * the form starts from the chosen user's roles.
 */
export function ChangeRolesDialog({
  user,
  ownAccount,
  onClose,
}: {
  user: User | null;
  ownAccount: boolean;
  onClose: () => void;
}) {
  const change = useSetUserRoles();
  const {
    register,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<ChangeRolesValues>({
    resolver: zodResolver(changeRolesSchema(ownAccount)),
    defaultValues: { roles: user?.roles ?? [] },
  });
  return (
    <Dialog
      open={user !== null}
      title={`Change roles of ${user?.displayName ?? 'the user'}`}
      onClose={onClose}
      footer={
        <>
          <Button onClick={onClose}>Cancel</Button>
          <Button variant="primary" type="submit" form="change-roles" loading={change.isPending}>
            Save roles
          </Button>
        </>
      }
    >
      <form
        id="change-roles"
        className={styles.form}
        noValidate
        onSubmit={(e) =>
          void handleSubmit((values) =>
            user
              ? change.mutate(
                  { id: user.id, roles: values.roles },
                  {
                    onSuccess: () => {
                      toast.success('Roles changed.');
                      onClose();
                    },
                    onError: (error) => {
                      if (isApiError(error) && error.code === 'OWN_ACCOUNT')
                        setError('roles', { message: I.I13 });
                      else
                        toast.error(
                          isApiError(error) && error.status === 0 ? ERR.ERR13 : ERR.ERR19('not available'),
                        );
                    },
                  },
                )
              : undefined,
          )(e)
        }
      >
        <fieldset
          className={styles.roles}
          aria-describedby={errors.roles ? 'change-roles-error' : 'change-roles-hint'}
        >
          <legend>Roles</legend>
          {roles.map((r) => (
            <Checkbox key={r} label={roleNames[r]} value={r} {...register('roles')} />
          ))}
          {errors.roles ? (
            <p id="change-roles-error" className={styles.error}>
              {errors.roles.message}
            </p>
          ) : null}
        </fieldset>
        <p id="change-roles-hint">{ownAccount ? I.I13 : I.I14}</p>
      </form>
    </Dialog>
  );
}
