import { useEffect, useRef } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { problemKeys } from '@/entities/problem';
import { useConnectionStore } from '@/shared/api';

/** How often the page asks whether the platform answers again. */
const ASK_EVERY_MS = 5_000;

/**
 * Waits for a platform that does not answer and then loads the open page again, so nobody has to press anything. True
 * while a new version of the site starts.
 */
export function useReconnect(): boolean {
  const client = useQueryClient();
  const away = useConnectionStore((s) => s.lost || s.updating);
  const wasAway = useRef(false);
  useEffect(() => {
    if (!away) {
      if (wasAway.current) void client.refetchQueries({ type: 'active' });
      wasAway.current = false;
      return;
    }
    wasAway.current = true;
    // A small list that every page has for the menu; its success clears the banner.
    const timer = window.setInterval(
      () => void client.refetchQueries({ queryKey: problemKeys.types }),
      ASK_EVERY_MS,
    );
    return () => window.clearInterval(timer);
  }, [away, client]);
  return useConnectionStore((s) => s.updating);
}
