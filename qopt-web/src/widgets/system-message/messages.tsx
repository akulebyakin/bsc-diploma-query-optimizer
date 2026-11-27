import { homePath } from '@/entities/project';
import { useCurrentUser } from '@/entities/session';
import { ERR } from '@/shared/config/messages';
import { ButtonLink } from '@/shared/ui';
import { SystemPage } from './SystemPage';

/** Start page for the way back: the home project's Problems, or the project list when there is none. */
function useHome(): string {
  const user = useCurrentUser();
  return homePath(user?.lastProjectId);
}

export function AccessDeniedMessage() {
  const home = useHome();
  return (
    <SystemPage
      title="Access denied"
      text={ERR.ERR17}
      action={
        <ButtonLink to={home} variant="primary">
          Back to Problems
        </ButtonLink>
      }
    />
  );
}

export function NotFoundMessage() {
  const home = useHome();
  return (
    <SystemPage
      title="Page not found"
      text={ERR.ERR18}
      action={
        <ButtonLink to={home} variant="primary">
          Back to Problems
        </ButtonLink>
      }
    />
  );
}
