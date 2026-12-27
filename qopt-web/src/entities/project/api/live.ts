import { useEffect, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { api, type LiveIngest } from '@/shared/api';
import { env } from '@/shared/config/env';
import { projectKeys } from './projects';

/** live: events arrive; connecting: first attempt; unavailable: the stream is down and is retried with backoff. */
export type LiveStatus = 'connecting' | 'live' | 'unavailable';

export interface LiveIngestState {
  status: LiveStatus;
  /** Newest figures from the stream or, while it is down, from the snapshot poll; null before the first. */
  data: LiveIngest | null;
  /** Browser time (ms) when `data` was received. */
  receivedAt: number | null;
}

/** First retry after 1 s, doubling up to 30 s; ±20% jitter so that many tabs do not reconnect at once. */
export const BACKOFF_START_MS = 1000;
export const BACKOFF_MAX_MS = 30_000;
/** Snapshot poll while the stream is down (the documented real-time channel is the stream). */
export const FALLBACK_POLL_MS = 5000;

/** The server sends a snapshot as soon as a stream opens; without it, the connection leads nowhere. */
export const FIRST_EVENT_MS = 5000;
/** The server sends a snapshot every 15 s; two missing ones mean a connection that broke without an error. */
export const SILENCE_MS = 35_000;

export function backoffDelay(attempt: number, random: () => number = Math.random): number {
  const base = Math.min(BACKOFF_MAX_MS, BACKOFF_START_MS * 2 ** attempt);
  return Math.round(base * (0.8 + 0.4 * random()));
}

export const liveStreamUrl = (projectId: number) =>
  `${env.apiBaseUrl.replace(/\/$/, '')}/projects/${projectId}/live/stream`;

/**
 * Live ingest telemetry of a project (operation streamLiveIngest, docs/realtime/README.md): a Server-Sent Events
 * stream with the session cookie (EventSource sends cookies of the same origin, never custom headers). On an error
 * the stream is closed and opened again after an exponential backoff; the server's `reconnect` event (end of the
 * stream's lifetime) reconnects at once. A silent stream counts as an error too: a browser reports neither a replica
 * that is gone nor a network that changed. While the stream is down, the snapshot operation getLiveIngest is polled
 * every 5 seconds as a fallback, and the status stays "unavailable" so that the page says so.
 */
export function useLiveIngest(projectId: number): LiveIngestState {
  const [stream, setStream] = useState<LiveIngestState>({
    status: 'connecting',
    data: null,
    receivedAt: null,
  });

  useEffect(() => {
    if (!Number.isFinite(projectId)) return undefined;
    let source: EventSource | null = null;
    let timer: number | undefined;
    let watchdog: number | undefined;
    let attempt = 0;
    let disposed = false;
    setStream({ status: 'connecting', data: null, receivedAt: null });

    const expectEventWithin = (ms: number) => {
      window.clearTimeout(watchdog);
      watchdog = window.setTimeout(retry, ms);
    };

    const onData = (event: MessageEvent<string>) => {
      let data: LiveIngest;
      try {
        data = JSON.parse(event.data) as LiveIngest;
      } catch {
        return; // not a telemetry event; the next snapshot replaces it
      }
      attempt = 0;
      expectEventWithin(SILENCE_MS);
      setStream({ status: 'live', data, receivedAt: Date.now() });
    };

    function retry() {
      window.clearTimeout(watchdog);
      source?.close();
      source = null;
      if (disposed) return;
      const delay = backoffDelay(attempt);
      attempt += 1;
      setStream((s) => ({ ...s, status: 'unavailable' }));
      timer = window.setTimeout(connect, delay);
    }

    function connect() {
      if (disposed) return;
      if (typeof EventSource === 'undefined') {
        setStream((s) => ({ ...s, status: 'unavailable' }));
        return;
      }
      source = new EventSource(liveStreamUrl(projectId), { withCredentials: true });
      source.addEventListener('snapshot', onData);
      source.addEventListener('batch', onData);
      source.addEventListener('reconnect', () => {
        source?.close();
        source = null;
        connect();
      });
      source.onerror = retry;
      expectEventWithin(FIRST_EVENT_MS);
    }

    connect();
    return () => {
      disposed = true;
      window.clearTimeout(timer);
      window.clearTimeout(watchdog);
      source?.close();
    };
  }, [projectId]);

  const fallback = useQuery({
    queryKey: projectKeys.live(projectId),
    queryFn: ({ signal }) => api.get<LiveIngest>(`/projects/${projectId}/live`, { signal }),
    enabled: Number.isFinite(projectId) && stream.status === 'unavailable',
    refetchInterval: FALLBACK_POLL_MS,
    meta: { handlesErrors: true },
  });

  if (stream.status === 'unavailable' && fallback.data && fallback.dataUpdatedAt > (stream.receivedAt ?? 0)) {
    return { status: 'unavailable', data: fallback.data, receivedAt: fallback.dataUpdatedAt };
  }
  return stream;
}
