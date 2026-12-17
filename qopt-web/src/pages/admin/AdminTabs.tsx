import { paths } from '@/shared/config/routes';
import { Tabs } from '@/shared/ui';

export function AdminTabs() {
  return (
    <Tabs
      label="Administration"
      tabs={[
        { to: paths.adminUsers, label: 'Users' },
        { to: paths.adminProjects, label: 'Projects' },
        { to: paths.adminAssistant, label: 'Assistant' },
      ]}
    />
  );
}
