import { createElement, type ReactNode } from 'react';
import { act, renderHook } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  backoffDelay,
  BACKOFF_MAX_MS,
  FIRST_EVENT_MS,
  liveStreamUrl,
  SILENCE_MS,
  useLiveIngest,
} from './live';
import type { LiveIngest } from '@/shared/api';

/** Minimal EventSource stand-in: jsdom has none, and the tests decide when events and errors happen. */
class FakeEventSource {
  static instances: FakeEventSource[] = [];
  readonly url: string;
  readonly withCredentials: boolean;
  onerror: ((event: Event) => void) | null = null;
  closed = false;
  private listeners = new Map<string, ((event: MessageEvent<string>) => void)[]>();

  constructor(url: string, init?: EventSourceInit) {
    this.url = url;
    this.withCredentials = Boolean(init?.withCredentials);
    FakeEventSource.instances.push(this);
  }

  addEventListener(name: string, listener: (event: MessageEvent<string>) => void) {
    this.listeners.set(name, [...(this.listeners.get(name) ?? []), listener]);
  }

  close() {
    this.closed = true;
  }

  emit(name: string, data: unknown) {
    const event = new MessageEvent<string>(name, { data: JSON.stringify(data) });
    this.listeners.get(name)?.forEach((listener) => listener(event));
  }

  fail() {
    this.onerror?.(new Event('error'));
  }

  static latest(): FakeEventSource {
    return FakeEventSource.instances[FakeEventSource.instances.length - 1]!;
  }
}

const snapshot = (over: Partial<LiveIngest> = {}): LiveIngest => ({
  projectId: 1,
  generatedAt: '2026-12-03T12:00:00Z',
  totalStatements: 1840,
  totalBatches: 19,
  endpoints: 6,
  lastReceivedAt: '2026-12-03T11:59:58Z',
  lastBatchId: 19,
  lastMinute: { seconds: 60, batches: 1, statements: 40, statementsPerSecond: 0.67 },
  lastFiveMinutes: { seconds: 300, batches: 3, statements: 120, statementsPerSecond: 0.4 },
  slowestEndpoints: [],
  requestsPerSecond: 3.2,
  ...over,
});

function start() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const wrapper = ({ children }: { children: ReactNode }) =>
    createElement(QueryClientProvider, { client }, children);
  return renderHook(() => useLiveIngest(1), { wrapper }).result;
}

describe('useLiveIngest (docs/realtime/README.md)', () => {
  beforeEach(() => {
    FakeEventSource.instances = [];
    vi.stubGlobal('EventSource', FakeEventSource);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('opens the stream with the session cookie and updates the figures without a reload', () => {
    const live = start();
    const source = FakeEventSource.latest();
    expect(source.url).toBe(liveStreamUrl(1));
    expect(source.withCredentials).toBe(true);
    expect(live.current.status).toBe('connecting');

    act(() => source.emit('snapshot', snapshot()));
    expect(live.current).toMatchObject({ status: 'live', data: { totalStatements: 1840 } });

    act(() => source.emit('batch', snapshot({ totalStatements: 1880, requestsPerSecond: 4 })));
    expect(live.current.data).toMatchObject({ totalStatements: 1880, requestsPerSecond: 4 });
  });

  it('is unavailable when the stream drops, keeps the last figures and reconnects with backoff', () => {
    vi.useFakeTimers();
    vi.spyOn(Math, 'random').mockReturnValue(0.5); // no jitter: 1 s, 2 s, 4 s ...
    const live = start();
    const first = FakeEventSource.latest();
    act(() => first.emit('snapshot', snapshot()));

    act(() => first.fail());
    expect(first.closed).toBe(true);
    expect(live.current).toMatchObject({ status: 'unavailable', data: { totalStatements: 1840 } });

    act(() => {
      vi.advanceTimersByTime(999);
    });
    expect(FakeEventSource.instances).toHaveLength(1);
    act(() => {
      vi.advanceTimersByTime(1);
    });
    expect(FakeEventSource.instances).toHaveLength(2);

    act(() => FakeEventSource.latest().fail());
    act(() => {
      vi.advanceTimersByTime(1999);
    });
    expect(FakeEventSource.instances).toHaveLength(2);
    act(() => {
      vi.advanceTimersByTime(1);
    });
    expect(FakeEventSource.instances).toHaveLength(3);

    act(() => FakeEventSource.latest().emit('snapshot', snapshot({ totalStatements: 1900 })));
    expect(live.current).toMatchObject({ status: 'live', data: { totalStatements: 1900 } });
  });

  it('gives up a stream that opens but never sends its first snapshot', () => {
    vi.useFakeTimers();
    const live = start();
    act(() => {
      vi.advanceTimersByTime(FIRST_EVENT_MS);
    });
    expect(FakeEventSource.latest().closed).toBe(true);
    expect(live.current.status).toBe('unavailable');
  });

  it('gives up a stream that falls silent without an error', () => {
    vi.useFakeTimers();
    const live = start();
    act(() => FakeEventSource.latest().emit('snapshot', snapshot()));
    act(() => {
      vi.advanceTimersByTime(SILENCE_MS - 1);
    });
    expect(live.current.status).toBe('live');
    act(() => {
      vi.advanceTimersByTime(1);
    });
    expect(live.current.status).toBe('unavailable');
    expect(FakeEventSource.latest().closed).toBe(true);
  });

  it('reconnects at once without a warning when the server ends the stream', () => {
    const live = start();
    const first = FakeEventSource.latest();
    act(() => first.emit('snapshot', snapshot()));
    act(() => first.emit('reconnect', {}));
    expect(first.closed).toBe(true);
    expect(FakeEventSource.instances).toHaveLength(2);
    expect(live.current.status).toBe('live');
  });
});

describe('backoffDelay', () => {
  it('doubles from 1 s up to 30 s with ±20% jitter', () => {
    expect([0, 1, 2, 3, 4, 5, 6].map((a) => backoffDelay(a, () => 0.5))).toEqual([
      1000, 2000, 4000, 8000, 16000, 30000, 30000,
    ]);
    expect(backoffDelay(0, () => 0)).toBe(800);
    expect(backoffDelay(10, () => 1)).toBe(BACKOFF_MAX_MS * 1.2);
  });
});
