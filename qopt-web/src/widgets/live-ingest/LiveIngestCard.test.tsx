import { act, render, screen, within } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { backoffDelay, BACKOFF_MAX_MS, liveStreamUrl, useLiveIngest } from '@/entities/project';
import type { LiveIngest } from '@/shared/api';
import { L } from '@/shared/config/messages';
import { LiveIngestCard } from './LiveIngestCard';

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
  slowestEndpoints: [
    { name: 'GET /owners', statements: 100, requests: 20, meanDurationMs: 4.2, p95DurationMs: 19.05 },
    { name: 'GET /vets', statements: 20, requests: 20, meanDurationMs: 0.4, p95DurationMs: 0.85 },
  ],
  ...over,
});

function Harness() {
  return <LiveIngestCard live={useLiveIngest(1)} />;
}

function renderCard() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(
    <QueryClientProvider client={client}>
      <Harness />
    </QueryClientProvider>,
  );
}

const total = () => screen.getByTestId('live-total-statements');

describe('LiveIngestCard with useLiveIngest (SCR-04 live ingest, docs/realtime/README.md)', () => {
  beforeEach(() => {
    FakeEventSource.instances = [];
    vi.stubGlobal('EventSource', FakeEventSource);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  it('opens the stream with the session cookie and updates the figures without a reload', () => {
    renderCard();
    const source = FakeEventSource.latest();
    expect(source.url).toBe(liveStreamUrl(1));
    expect(source.withCredentials).toBe(true);
    expect(screen.getByText('Connecting')).toBeInTheDocument();

    act(() => source.emit('snapshot', snapshot()));
    expect(total()).toHaveTextContent('1,840');
    expect(screen.getByText('Live')).toBeInTheDocument();

    act(() =>
      source.emit(
        'batch',
        snapshot({
          totalStatements: 1880,
          lastMinute: { seconds: 60, batches: 2, statements: 80, statementsPerSecond: 1.33 },
        }),
      ),
    );
    expect(total()).toHaveTextContent('1,880');
    const card = screen.getByRole('region', { name: 'Live ingest' });
    expect(within(card).getByText(/80 statements in 2 batches/)).toBeInTheDocument();
    expect(within(card).getByText('(1.33/s)')).toBeInTheDocument();
    expect(screen.queryByText(L.UNAVAILABLE_TITLE)).not.toBeInTheDocument();
  });

  it('lists the statement time per endpoint and replaces it when a batch arrives', () => {
    renderCard();
    const source = FakeEventSource.latest();
    act(() => source.emit('snapshot', snapshot()));

    const table = screen.getByRole('table', { name: L.ENDPOINTS_TITLE });
    const rows = within(table).getAllByRole('row').slice(1);
    expect(rows).toHaveLength(2);
    expect(within(rows[0]!).getByRole('rowheader')).toHaveTextContent('GET /owners');
    expect(rows[0]).toHaveTextContent('100');
    expect(rows[0]).toHaveTextContent('4.20 ms');
    expect(rows[0]).toHaveTextContent('19.1 ms');
    expect(rows[1]).toHaveTextContent('0.850 ms');

    act(() =>
      source.emit(
        'batch',
        snapshot({
          slowestEndpoints: [
            { name: 'POST /owners', statements: 3, requests: 1, meanDurationMs: 40, p95DurationMs: 61.5 },
          ],
        }),
      ),
    );
    const updated = within(screen.getByRole('table', { name: L.ENDPOINTS_TITLE }))
      .getAllByRole('row')
      .slice(1);
    expect(updated).toHaveLength(1);
    expect(updated[0]).toHaveTextContent('POST /owners');
    expect(updated[0]).toHaveTextContent('61.5 ms');
  });

  it('says so when no endpoint sent statements in the last five minutes', () => {
    renderCard();
    act(() => FakeEventSource.latest().emit('snapshot', snapshot({ slowestEndpoints: [] })));
    expect(screen.getByText(L.ENDPOINTS_EMPTY)).toBeInTheDocument();
    expect(screen.queryByRole('table', { name: L.ENDPOINTS_TITLE })).not.toBeInTheDocument();
  });

  it('says that live data is unavailable when the stream drops and reconnects with backoff', () => {
    vi.useFakeTimers();
    vi.spyOn(Math, 'random').mockReturnValue(0.5); // no jitter: 1 s, 2 s, 4 s ...
    renderCard();
    const first = FakeEventSource.latest();
    act(() => first.emit('snapshot', snapshot()));

    act(() => first.fail());
    expect(first.closed).toBe(true);
    expect(screen.getByText(L.UNAVAILABLE_TITLE)).toBeInTheDocument();
    expect(screen.getByText('Not live')).toBeInTheDocument();
    expect(total()).toHaveTextContent('1,840'); // the last figures stay, with their time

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
    expect(screen.queryByText(L.UNAVAILABLE_TITLE)).not.toBeInTheDocument();
    expect(total()).toHaveTextContent('1,900');
  });

  it('reconnects at once without a warning when the server ends the stream', () => {
    renderCard();
    const first = FakeEventSource.latest();
    act(() => first.emit('snapshot', snapshot()));
    act(() => first.emit('reconnect', {}));
    expect(first.closed).toBe(true);
    expect(FakeEventSource.instances).toHaveLength(2);
    expect(screen.queryByText(L.UNAVAILABLE_TITLE)).not.toBeInTheDocument();
  });

  it('says that live data is unavailable before any figures arrived', () => {
    vi.useFakeTimers();
    renderCard();
    act(() => FakeEventSource.latest().fail());
    expect(screen.getByText(L.UNAVAILABLE_TITLE)).toBeInTheDocument();
    expect(screen.getByText(L.UNAVAILABLE_NO_DATA)).toBeInTheDocument();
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
