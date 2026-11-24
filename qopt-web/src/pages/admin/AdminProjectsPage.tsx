import { ProjectsList } from '@/widgets/projects-list';
import { AdminTabs } from './AdminTabs';

/** Administration > Projects: the projects list (SCR-02) inside the Administration tabs. */
export function AdminProjectsPage() {
  return <ProjectsList title="Administration" tabs={<AdminTabs />} />;
}
