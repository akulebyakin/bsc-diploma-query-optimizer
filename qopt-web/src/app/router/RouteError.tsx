import { useRouteError } from 'react-router';
import { ServerErrorPage } from '@/widgets/system-message';
import { useEffect, useMemo } from 'react';
import { logger } from '@/shared/lib/logger';

/** Route-level error element: a failed lazy chunk or a render error shows ERR-19 and is logged once. */
export function RouteError() {
  const error = useRouteError();
  const reference = useMemo(
    () =>
      Math.random()
        .toString(16)
        .slice(2, 10)
        .toUpperCase()
        .replace(/(.{4})/, '$1-'),
    [],
  );
  useEffect(() => {
    logger.error('Route error', {
      reference,
      message: error instanceof Error ? error.message : String(error),
    });
  }, [error, reference]);
  return <ServerErrorPage reference={reference} />;
}
