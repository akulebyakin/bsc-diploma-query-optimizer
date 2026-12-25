import { useState } from 'react';
import { useMembers, useProject, useProjectId, useRemoveMember } from '@/entities/project';
import { AddMemberDialog } from '@/features/manage-members';
import type { ProjectMember } from '@/shared/api';
import { C, E, S } from '@/shared/config/messages';
import { formatDate } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  Button,
  ConfirmDialog,
  EmptyState,
  InlineError,
  PageHeader,
  SkeletonRows,
  Table,
  tableStyles,
  toast,
} from '@/shared/ui';
import { SettingsTabs } from './SettingsTabs';

/** SCR-17 Project settings > Members: who may open the project; its owner changes the list (ADR 0073). */
export function MembersPage() {
  const projectId = useProjectId();
  const project = useProject(projectId);
  const members = useMembers(projectId);
  const remove = useRemoveMember(projectId);
  const [adding, setAdding] = useState(false);
  const [target, setTarget] = useState<ProjectMember | null>(null);
  const skeleton = useDelayedFlag(members.isPending);
  const canManage = project.data?.canManage ?? false;
  const addButton = canManage ? (
    <Button variant="primary" icon="plus" onClick={() => setAdding(true)}>
      Add member
    </Button>
  ) : null;

  return (
    <>
      <PageHeader
        title="Project settings"
        info="Only members and administrators see this project."
        breadcrumbs={[{ label: project.data?.name ?? 'Project' }, { label: 'Project settings' }]}
        actions={addButton}
      />
      <SettingsTabs projectId={projectId} />
      {members.isError ? (
        <InlineError noun="members" onRetry={() => void members.refetch()} retrying={members.isFetching} />
      ) : members.isPending ? (
        skeleton ? (
          <SkeletonRows rows={2} label="Loading members" />
        ) : null
      ) : members.data.length === 0 ? (
        <EmptyState message={E.E09} action={addButton} />
      ) : (
        <Table caption="Members">
          <thead>
            <tr>
              <th scope="col">Name</th>
              <th scope="col">E-mail</th>
              <th scope="col">Access</th>
              <th scope="col">Added</th>
              {canManage ? (
                <th scope="col">
                  <span className="visually-hidden">Actions</span>
                </th>
              ) : null}
            </tr>
          </thead>
          <tbody>
            {members.data.map((m) => (
              <tr key={m.userId}>
                <td>{m.displayName}</td>
                <td>{m.email}</td>
                <td>{m.owner ? 'Owner' : 'Member'}</td>
                <td>{formatDate(m.addedAt)}</td>
                {canManage ? (
                  <td className={tableStyles.num}>
                    {m.owner ? null : (
                      <Button onClick={() => setTarget(m)} aria-label={`Remove ${m.displayName}`}>
                        Remove
                      </Button>
                    )}
                  </td>
                ) : null}
              </tr>
            ))}
          </tbody>
        </Table>
      )}
      <AddMemberDialog projectId={projectId} open={adding} onClose={() => setAdding(false)} />
      <ConfirmDialog
        open={target !== null}
        title="Remove this member?"
        text={target ? C.C06.text(target.displayName) : ''}
        confirmLabel={C.C06.confirm}
        cancelLabel={C.C06.cancel}
        danger
        loading={remove.isPending}
        onCancel={() => setTarget(null)}
        onConfirm={() =>
          target &&
          remove.mutate(target.userId, {
            onSuccess: () => toast.success(S.S07),
            onSettled: () => setTarget(null),
          })
        }
      />
    </>
  );
}
