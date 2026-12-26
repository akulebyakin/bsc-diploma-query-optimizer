import { paths } from '@/shared/config/routes';
import { Tabs } from '@/shared/ui';

export function SettingsTabs({ projectId }: { projectId: number }) {
  return (
    <Tabs
      label="Project settings"
      tabs={[
        { to: paths.connection(projectId), label: 'Connection' },
        { to: paths.snapshots(projectId), label: 'Database copies' },
        { to: paths.members(projectId), label: 'Members' },
        { to: paths.repository(projectId), label: 'GitHub' },
      ]}
    />
  );
}
