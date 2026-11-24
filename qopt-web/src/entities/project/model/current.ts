import { useParams } from 'react-router';

/** The project of the address (/projects/:projectId/...); NaN outside project pages. */
export function useProjectId(): number {
  const { projectId } = useParams();
  return Number(projectId);
}
