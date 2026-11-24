import { lastProject } from '@/entities/project';
import { paths } from '@/shared/config/routes';
import { ERR } from '@/shared/config/messages';
import { ButtonLink } from '@/shared/ui';
import { SystemPage } from './SystemPage';

const home = () => paths.problems(lastProject() ?? 1);

export function AccessDeniedMessage() {
  return (
    <SystemPage
      title="Access denied"
      text={ERR.ERR17}
      action={
        <ButtonLink to={home()} variant="primary">
          Back to Problems
        </ButtonLink>
      }
    />
  );
}

export function NotFoundMessage() {
  return (
    <SystemPage
      title="Page not found"
      text={ERR.ERR18}
      action={
        <ButtonLink to={home()} variant="primary">
          Back to Problems
        </ButtonLink>
      }
    />
  );
}
