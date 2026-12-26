import type { ConnectionStatus } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { formatAgo } from '@/shared/lib/format';
import { Banner, ButtonLink } from '@/shared/ui';

/** Shown only when the user has to act: the application went quiet or sends an old key (ADR 0060). */
export function ConnectionBanner({
  projectId,
  connection,
}: {
  projectId: number;
  connection: ConnectionStatus | undefined;
}) {
  if (connection?.state !== 'SILENT' && connection?.state !== 'REJECTED') return null;
  const rejected = connection.state === 'REJECTED';
  const lastContact = connection.lastDataAt ?? connection.lastSeenAt;
  return (
    <Banner
      tone={rejected ? 'error' : 'warning'}
      action={
        <ButtonLink to={paths.connection(projectId)} variant="secondary">
          Check
        </ButtonLink>
      }
    >
      {rejected
        ? 'Wrong key: the application sends the old access key.'
        : `The application is not connected${lastContact ? `, last contact ${formatAgo(lastContact)}` : ''}.`}
    </Banner>
  );
}
