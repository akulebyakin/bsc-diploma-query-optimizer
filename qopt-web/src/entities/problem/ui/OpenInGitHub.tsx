import { ButtonLink, Icon } from '@/shared/ui';
import { useCodePlace } from '../api/problems';

/** Link to the place of a problem in the connected repository (ADR 0106); nothing when the server found none. */
export function OpenInGitHub({ problemId }: { problemId: number }) {
  const { data } = useCodePlace(problemId);
  if (!data?.url) return null;
  return (
    <ButtonLink to={data.url} target="_blank" rel="noreferrer">
      {data.target === 'FILE' ? 'Open file in GitHub' : 'Open in GitHub'}
      <Icon name="external-link" />
    </ButtonLink>
  );
}
