import { useState } from 'react';
import { useProject, useProjectId } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { useSnapshots } from '@/entities/snapshot';
import { AddSnapshotDialog } from '@/features/add-snapshot';
import { E, I } from '@/shared/config/messages';
import { formatBytes, formatDate } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  Banner,
  Button,
  EmptyState,
  InlineError,
  PageHeader,
  SkeletonRows,
  Table,
  tableStyles,
} from '@/shared/ui';
import { SettingsTabs } from './SettingsTabs';

/** SCR-12 Project settings > Database copies. */
export function SnapshotsPage() {
  const projectId = useProjectId();
  const user = useCurrentUser();
  const project = useProject(projectId);
  const snapshots = useSnapshots(projectId);
  const [adding, setAdding] = useState(false);
  const skeleton = useDelayedFlag(snapshots.isPending);
  const mayAdd = can(user, 'addSnapshot') && snapshots.data?.folderConfigured !== false;
  const addButton = mayAdd ? (
    <Button variant="primary" icon="plus" onClick={() => setAdding(true)}>
      Add database copy
    </Button>
  ) : null;

  return (
    <>
      <PageHeader
        title="Project settings"
        breadcrumbs={[{ label: project.data?.name ?? 'Project' }, { label: 'Project settings' }]}
        actions={addButton}
      />
      <SettingsTabs projectId={projectId} />
      {snapshots.data?.folderConfigured === false ? <Banner tone="info">{I.I10}</Banner> : null}
      {snapshots.isError ? (
        <InlineError
          noun="database copies"
          onRetry={() => void snapshots.refetch()}
          retrying={snapshots.isFetching}
        />
      ) : snapshots.isPending ? (
        skeleton ? (
          <SkeletonRows rows={2} label="Loading database copies" />
        ) : null
      ) : snapshots.data.items.length === 0 ? (
        <EmptyState message={E.E08} action={addButton} />
      ) : (
        <Table caption="Database copies">
          <thead>
            <tr>
              <th scope="col">File</th>
              <th scope="col">PostgreSQL version</th>
              <th scope="col" className={tableStyles.num}>
                Size
              </th>
              <th scope="col">Registered</th>
              <th scope="col">Registered by</th>
            </tr>
          </thead>
          <tbody>
            {snapshots.data.items.map((s) => (
              <tr key={s.id}>
                <td className={tableStyles.code}>{s.fileName}</td>
                <td>{s.serverVersion}</td>
                <td className={tableStyles.num}>{formatBytes(s.sizeBytes)}</td>
                <td>{formatDate(s.registeredAt)}</td>
                <td>{s.registeredBy ?? 'System'}</td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
      <AddSnapshotDialog projectId={projectId} open={adding} onClose={() => setAdding(false)} />
    </>
  );
}
