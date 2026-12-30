import { memo, useEffect, useMemo, useRef, useState, type PointerEvent } from 'react';
import type { QueryFigures, QueryOrigin, QueryStatistics } from '@/shared/api';
import { L } from '@/shared/config/messages';
import { cx } from '@/shared/lib/cx';
import { formatCompact, formatCount, formatDay, formatTimeWithSeconds } from '@/shared/lib/format';
import { InfoTip } from '@/shared/ui';
import { ms, totalTime } from './figures';
import { failedRunsOf, ORIGINS } from './origins';
import { dotsOf, nearest, ticksOf, type Dot } from './stream';
import styles from './Monitor.module.css';

const MINUTE = 60_000;
const NO_FIGURES: QueryFigures = {
  executions: 0,
  failed: 0,
  totalMs: 0,
  meanMs: null,
  p95Ms: null,
  maxMs: null,
};

/** The queries of the last minute as dots that move with the time, under the figures of the period. */
export function QueryStream({
  data,
  origin,
  receivedAt,
}: {
  data: QueryStatistics;
  origin: QueryOrigin | null;
  /** When the answer arrived, by the clock of the browser. */
  receivedAt: number;
}) {
  const { latest } = data;
  // an older minute stands still: nothing has run since
  const live = latest.endAt === data.endAt;
  const dots = useMemo(() => dotsOf(latest, origin), [latest, origin]);
  const layer = useRef<HTMLDivElement>(null);
  const [hot, setHot] = useState<Dot | null>(null);
  const shownDot = hot && dots.find((d) => d.id === hot.id);

  useEffect(() => {
    // jsdom and old browsers have no Element.animate; the dots then move with every answer only
    if (!live || !layer.current?.animate) return undefined;
    const animation = layer.current.animate(
      [{ transform: 'translateX(0)' }, { transform: 'translateX(-100%)' }],
      { duration: MINUTE, fill: 'forwards' },
    );
    animation.currentTime = Date.now() - receivedAt;
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) animation.pause();
    return () => animation.cancel();
  }, [live, receivedAt]);

  function point(e: PointerEvent<HTMLDivElement>) {
    const box = e.currentTarget.getBoundingClientRect();
    const left = layer.current?.getBoundingClientRect().left ?? box.left;
    setHot(
      nearest(dots, { x: e.clientX - box.left, y: e.clientY - box.top }, box, (box.left - left) / box.width),
    );
  }

  const f =
    origin === null ? data.total : (data.origins.find((o) => o.origin === origin)?.figures ?? NO_FIGURES);
  const name = origin === null ? 'Queries' : `${ORIGINS[origin].label} queries`;
  return (
    <section className={styles.sky} aria-label={`${name} now`}>
      <dl className={styles.figures}>
        <div>
          <dt>
            Queries
            <InfoTip label="About the dots">{L.STREAM_HINT(latest.shown.length, latest.executions)}</InfoTip>
          </dt>
          <dd title={formatCount(f.executions)}>{formatCompact(f.executions)}</dd>
        </div>
        <div>
          <dt>Average</dt>
          <dd>{f.meanMs == null ? '–' : ms(f.meanMs)}</dd>
        </div>
        <div>
          <dt>In the database</dt>
          <dd>{totalTime(f.totalMs)}</dd>
        </div>
        <div>
          <dt>Failed queries</dt>
          <dd>{formatCompact(f.failed)}</dd>
        </div>
        {origin === null ? null : <RunFigures data={data} origin={origin} />}
      </dl>
      <div className={styles.plot}>
        {ticksOf(latest).map((t) => (
          <span key={t.label} className={styles.tick} style={{ bottom: `${t.y * 100}%` }}>
            <span>{t.label}</span>
          </span>
        ))}
        <div
          className={styles.window}
          role="img"
          aria-label={`${formatCount(dots.length)} ${name.replace('Queries', 'queries')} of one minute by start and duration`}
          onPointerMove={point}
          onPointerDown={point}
          onPointerLeave={() => setHot(null)}
        >
          <div ref={layer} className={styles.layer}>
            <Dots dots={dots} />
            {shownDot ? <Tip dot={shownDot} /> : null}
          </div>
        </div>
      </div>
      <div className={styles.axis}>
        <span>{live ? '1 min ago' : formatDay(latest.startAt)}</span>
        <span>{live ? 'now' : formatTimeWithSeconds(latest.endAt)}</span>
      </div>
    </section>
  );
}

/** How the requests or runs of the chosen type ended; nothing for an application that does not say (ADR 0113). */
function RunFigures({ data, origin }: { data: QueryStatistics; origin: QueryOrigin }) {
  const runs = data.runs.find((r) => r.origin === origin);
  const queues = origin === 'KAFKA' ? data.queues : [];
  return (
    <>
      {runs ? (
        <div>
          <dt>{failedRunsOf(origin)}</dt>
          <dd title={L.OF_RUNS(formatCount(runs.runs))}>{formatCompact(runs.failed)}</dd>
        </div>
      ) : null}
      {runs && origin === 'TEMPORAL' ? (
        <div>
          <dt>Retries</dt>
          <dd>{formatCompact(runs.retried)}</dd>
        </div>
      ) : null}
      {runs?.meanWaitMs == null ? null : (
        <div>
          <dt>Wait in queue</dt>
          <dd>{ms(runs.meanWaitMs)}</dd>
        </div>
      )}
      {queues.length === 0 ? null : (
        <div>
          <dt>
            Unread messages
            <InfoTip label="Unread messages by topic">
              {queues.map((q) => (
                <span key={`${q.group} ${q.topic}`} className={styles.queue}>
                  <code>{q.topic}</code> {formatCount(q.messages)}
                </span>
              ))}
            </InfoTip>
          </dt>
          <dd>{formatCompact(queues.reduce((sum, q) => sum + q.messages, 0))}</dd>
        </div>
      )}
    </>
  );
}

const Dots = memo(function Dots({ dots }: { dots: readonly Dot[] }) {
  return dots.map((d) => (
    <i
      key={d.id}
      className={cx(styles.spot, d.slow && styles.slow, d.failed && styles.failed)}
      style={{ left: `${d.x * 100}%`, bottom: `${d.y * 100}%`, color: ORIGINS[d.query.origin].color }}
    />
  ));
});

function Tip({ dot: d }: { dot: Dot }) {
  return (
    <div
      className={cx(styles.tip, d.x > 0.5 && styles.tipLeft, d.y > 0.5 && styles.tipBelow)}
      style={{ left: `${d.x * 100}%`, bottom: `${d.y * 100}%` }}
    >
      <span>
        <b>{ms(d.durationMs)}</b> {d.failed ? 'failed · ' : ''}
        {d.query.endpoint ?? ORIGINS[d.query.origin].label}
      </span>
      <code>{d.query.query}</code>
    </div>
  );
}
