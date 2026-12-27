// Delay from a stored batch to the browser on a running platform (docs/realtime/README.md, "Latency"). Sends nothing:
// it listens to the batches that the project's own application sends. Paste into the console of a tab that is signed in
// to the platform, or run it there with a browser automation tool; the result is printed as JSON and kept in
// `window.qoptDelay`.
//
//   await measureBrowserDelay({ projectId: 4, events: 100, timeoutS: 1500 })
//
// Delay of one event = its arrival in the page - `lastReceivedAt` (the ingest service stored the batch). Two clocks are
// involved, so the server's clock is read with `GET .../live`, whose `generatedAt` was taken between the request and the
// answer. The reading with the shortest round trip wins; its error is at most half of that round trip (`clockErrorMs`).
// The clock is read before, during and after the run; `clockDriftMs` is how far the offsets moved apart.
async function measureBrowserDelay({ projectId, events = 100, timeoutS = 1500 }) {
  const base = `/api/v1/projects/${projectId}/live`;
  const now = () => performance.timeOrigin + performance.now();
  const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

  async function readClock(samples = 12) {
    const readings = [];
    for (let i = 0; i < samples; i += 1) {
      const sent = now();
      const response = await fetch(base, { cache: 'no-store' });
      const received = now();
      if (!response.ok) throw new Error(`GET ${base}: ${response.status}`);
      const { generatedAt } = await response.json();
      readings.push({ roundTripMs: received - sent, offsetMs: Date.parse(generatedAt) - (sent + received) / 2 });
      await pause(150);
    }
    return readings.sort((a, b) => a.roundTripMs - b.roundTripMs)[0];
  }

  const clocks = [await readClock()];
  const arrivals = [];
  let reconnects = 0;
  const started = now();
  await new Promise((resolve) => {
    let stream;
    const finish = () => {
      clearTimeout(timer);
      clearInterval(clock);
      stream.close();
      resolve();
    };
    const open = () => {
      stream = new EventSource(`${base}/stream`);
      stream.addEventListener('batch', (event) => {
        const at = now();
        const { lastBatchId, lastReceivedAt, generatedAt } = JSON.parse(event.data);
        arrivals.push({ at, lastBatchId, storedAt: Date.parse(lastReceivedAt), generatedAt: Date.parse(generatedAt) });
        if (arrivals.length >= events) finish();
      });
      stream.addEventListener('reconnect', () => {
        reconnects += 1;
        stream.close();
        open();
      });
    };
    const timer = setTimeout(finish, timeoutS * 1000);
    const clock = setInterval(() => readClock(5).then((reading) => clocks.push(reading), () => {}), 60_000);
    open();
  });
  clocks.push(await readClock());

  const best = [...clocks].sort((a, b) => a.roundTripMs - b.roundTripMs)[0];
  const offsets = clocks.map((reading) => reading.offsetMs);
  const summary = (values) => {
    const sorted = [...values].sort((a, b) => a - b);
    const at = (share) => sorted[Math.max(0, Math.ceil(share * sorted.length) - 1)];
    const round = (value) => (value === undefined ? null : Math.round(value * 10) / 10);
    return { n: sorted.length, medianMs: round(at(0.5)), p95Ms: round(at(0.95)), minMs: round(sorted[0]), maxMs: round(sorted.at(-1)) };
  };
  const result = {
    page: location.origin,
    projectId,
    startedAt: new Date(started).toISOString(),
    durationS: Math.round((now() - started) / 1000),
    streamReconnects: reconnects,
    clockOffsetMs: Math.round(best.offsetMs * 10) / 10,
    clockErrorMs: Math.round((best.roundTripMs / 2) * 10) / 10,
    clockDriftMs: Math.round((Math.max(...offsets) - Math.min(...offsets)) * 10) / 10,
    clockReadings: clocks.length,
    storedToBrowser: summary(arrivals.map((event) => event.at + best.offsetMs - event.storedAt)),
    generatedToBrowser: summary(arrivals.map((event) => event.at + best.offsetMs - event.generatedAt)),
    delaysMs: arrivals.map((event) => Math.round((event.at + best.offsetMs - event.storedAt) * 10) / 10),
    batchIds: arrivals.map((event) => event.lastBatchId),
  };
  window.qoptDelay = result;
  console.log(JSON.stringify(result));
  return result;
}
