import { useState } from 'react';
import { roleNames, useCurrentUser } from '@/entities/session';
import { useDeactivateUser, useUsers } from '@/entities/user';
import { AddUserDialog, ChangeRolesDialog } from '@/features/manage-users';
import type { User } from '@/shared/api';
import { C, I } from '@/shared/config/messages';
import { formatDateTime } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  Button,
  Chip,
  ConfirmDialog,
  InlineError,
  PageHeader,
  SkeletonRows,
  Table,
  tableStyles,
  toast,
} from '@/shared/ui';
import { AdminTabs } from './AdminTabs';

/** SCR-13 Administration > Users (Administrator only, guarded route). */
export function UsersPage() {
  const me = useCurrentUser();
  const users = useUsers();
  const deactivate = useDeactivateUser();
  const [adding, setAdding] = useState(false);
  const [target, setTarget] = useState<User | null>(null);
  const [editing, setEditing] = useState<User | null>(null);
  const skeleton = useDelayedFlag(users.isPending);

  return (
    <>
      <PageHeader
        title="Administration"
        actions={
          <Button variant="primary" icon="plus" onClick={() => setAdding(true)}>
            Add user
          </Button>
        }
      />
      <AdminTabs />
      {users.isError ? (
        <InlineError noun="users" onRetry={() => void users.refetch()} retrying={users.isFetching} />
      ) : users.isPending ? (
        skeleton ? (
          <SkeletonRows label="Loading users" />
        ) : null
      ) : (
        <Table caption="Users">
          <thead>
            <tr>
              <th scope="col">Name</th>
              <th scope="col">E-mail</th>
              <th scope="col">Roles</th>
              <th scope="col">Active</th>
              <th scope="col">Last sign-in</th>
              <th scope="col">
                <span className="visually-hidden">Actions</span>
              </th>
            </tr>
          </thead>
          <tbody>
            {users.data.map((u) => (
              <tr key={u.id}>
                <td>{u.displayName}</td>
                <td>{u.email}</td>
                <td>{u.roles.map((r) => roleNames[r]).join(', ')}</td>
                <td>
                  {u.active ? (
                    <Chip label="Active" tone="success" icon="check" />
                  ) : (
                    <Chip label="Deactivated" tone="neutral" icon="circle-minus" />
                  )}
                </td>
                <td>{u.lastSignInAt ? formatDateTime(u.lastSignInAt) : 'Never'}</td>
                <td className={tableStyles.num}>
                  <Button onClick={() => setEditing(u)} aria-label={`Change roles of ${u.displayName}`}>
                    Change roles
                  </Button>{' '}
                  {u.active ? (
                    u.id === me?.id ? (
                      <span title={I.I09}>
                        <Button disabled aria-describedby="i09">
                          Deactivate
                        </Button>
                        <span id="i09" className="visually-hidden">
                          {I.I09}
                        </span>
                      </span>
                    ) : (
                      <Button onClick={() => setTarget(u)}>Deactivate</Button>
                    )
                  ) : null}
                </td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
      <AddUserDialog open={adding} onClose={() => setAdding(false)} />
      <ChangeRolesDialog
        key={editing?.id ?? 'none'}
        user={editing}
        ownAccount={editing !== null && editing.id === me?.id}
        onClose={() => setEditing(null)}
      />
      <ConfirmDialog
        open={target !== null}
        title="Deactivate this user?"
        text={C.C05.text}
        confirmLabel={C.C05.confirm}
        cancelLabel={C.C05.cancel}
        danger
        loading={deactivate.isPending}
        onCancel={() => setTarget(null)}
        onConfirm={() =>
          target &&
          deactivate.mutate(target.id, {
            onSuccess: () => {
              toast.success('User deactivated.');
              setTarget(null);
            },
          })
        }
      />
    </>
  );
}
