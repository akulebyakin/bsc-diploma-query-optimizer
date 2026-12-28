import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router';
import {
  CONNECTION,
  ConnectionBadge,
  ConnectionBanner,
  useConnection,
  useEndpointAnalytics,
  useLiveIngest,
  useProject,
  useProjectId,
  type AnalyticsPeriod,
  type AnalyticsSource,
  type LiveIngestState,
  type WorkKind,
} from '@/entities/project';
import type { EndpointAnalytics, EndpointTimes } from '@/shared/api';
import { L } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatCount, formatDate, formatShare, formatTimeWithSeconds } from '@/shared/lib/format';
import { useDevice } from '@/shared/lib/device';
import { useDelayedFlag, useElapsedSeconds } from '@/shared/lib/hooks';
import { useEscape } from '@/shared/lib/use-escape';
import {
  Banner,
  Button,
  ButtonLink,
  EmptyState,
  FilterSelect,
  Icon,
  IconButton,
  InfoTip,
  InlineError,
  PageHeader,
  SegmentedControl,
  SkeletonRows,
} from '@/shared/ui';
import { EndpointDetails } from './EndpointDetails';
import { EndpointList, EndpointTable } from './EndpointTable';
import {
  averageOf,
  databaseShare,
  extremes,
  hasBackground,
  meansOf,
  ms,
  namedShare,
  visibleEndpoints,
  type SortKey,
} from './figures';
import { Legend, ResponseChart } from './ResponseChart';
import { useLiveFilters } from './useLiveFilters';
import styles from './LivePage.module.css';

const PERIODS: { value: AnalyticsPeriod; label: string }[] = [
  { value: '5m', label: '5 min' },
  { value: '1h', label: '1 h' },
  { value: '24h', label: '24 h' },
  { value: '7d', label: '7 d' },
  { value: 'all', label: 'All time' },
];
const SOURCES: { value: AnalyticsSource; label: string }[] = [
  { value: 'ALL', label: 'All' },
  { value: 'APPLICATION', label: 'Application' },
  { value: 'TESTS', label: 'Tests' },
];
const KINDS: { value: WorkKind; label: string }[] = [
  { value: 'ALL', label: 'All' },
  { value: 'HTTP', label: 'Requests' },
  { value: 'ACTIVITY', label: 'Activities' },
  { value: 'JOB', label: 'Jobs' },
  { value: 'LISTENER', label: 'Listeners' },
  { value: 'ASYNC', label: 'Async' },
  { value: 'OTHER', label: 'Other' },
];

const rate = (perSecond: number) =>
  perSecond === 0 ? '0' : perSecond >= 1 ? perSecond.toFixed(1) : perSecond.toFixed(2);

/** "Live": how long each endpoint takes, how much of it is the database, and what was found there (ADR 0076). */
export function LivePage() {
  const projectId = useProjectId();
  const navigate = useNavigate();
  const project = useProject(projectId);
  const connection = useConnection(projectId);
  const live = useLiveIngest(projectId);
  const { filters, update, hrefFor } = useLiveFilters();
  const [q, setQ] = useState('');
  const device = useDevice();
  const phone = device.widthClass === 'mobile' || device.widthClass === 'watch';
  const { period, source, kind, endpoint: selected } = filters;
  const analytics = useEndpointAnalytics(
    projectId,
    { period, source, kind },
    { batches: live.data?.totalBatches },
  );
  const details = useEndpointAnalytics(
    projectId,
    { period, source, kind, endpoint: selected ?? '' },
    { enabled: selected !== null },
  );
  const skeleton = useDelayedFlag(analytics.isPending);
  const data = analytics.data;

  useEffect(() => {
    document.title = 'Live - Query Optimizer';
  }, []);

  const visible = useMemo(
    () => visibleEndpoints(data?.endpoints ?? [], { q, sort: filters.sort, order: filters.order }),
    [data, q, filters.sort, filters.order],
  );
  const current = selected === null ? undefined : data?.endpoints.find((e) => e.name === selected);
  // the previous endpoint's series must not show under the new name
  const series = details.isPlaceholderData ? undefined : details.data;

  const close = useCallback(() => {
    void navigate(hrefFor(null));
    window.requestAnimationFrame(() =>
      document.querySelector<HTMLElement>(`[data-endpoint="${CSS.escape(selected ?? '')}"]`)?.focus(),
    );
  }, [navigate, hrefFor, selected]);
  useEscape(current !== undefined, close);

  const state = connection.data?.state;
  const requestsNow = live.data ? `${rate(live.data.requestsPerSecond)} requests / s` : null;
  const periodLabel = PERIODS.find((p) => p.value === period)?.label;
  // the filter appears with the first background work; a project without it keeps the simple page
  const background = kind !== 'ALL' || hasBackground(data?.endpoints ?? []);
  const unit = background && kind !== 'HTTP' ? 'runs' : 'requests';
  const named = kind === 'ALL' && background ? namedShare(data?.endpoints ?? []) : null;
  const nothingYet = data !== undefined && !data.firstRequestAt;

  if (current && device.panes === 1)
    return (
      <>
        <Link className={styles.back} to={hrefFor(null)}>
          <Icon name="chevron-left" />
          Live
        </Link>
        <section className={styles.fullPage} aria-label="Endpoint details">
          <PaneTitle key={current.name} as="h1" name={current.name} />
          <EndpointDetails
            projectId={projectId}
            endpoint={current}
            analytics={series}
            period={period}
            source={source}
          />
        </section>
      </>
    );

  return (
    <>
      <PageHeader
        title="Live"
        subtitle={
          phone
            ? undefined
            : [
                project.data?.name,
                nothingYet ? null : periodLabel,
                data && !nothingYet ? `${formatCount(data.requests)} ${unit}` : null,
              ]
                .filter(Boolean)
                .join(' · ')
        }
        meta={
          phone && state && !nothingYet ? (
            <span className={styles.rate}>
              <ConnectionBadge state={state} dotOnly />
              <span className="visually-hidden">{CONNECTION[state].label}</span>
              {requestsNow}
            </span>
          ) : undefined
        }
        actions={
          phone || nothingYet ? undefined : (
            <SegmentedControl
              legend="Period"
              name="live-period"
              value={period}
              options={PERIODS}
              onChange={(p) => update({ period: p })}
              hideLegend
            />
          )
        }
      />
      <ConnectionBanner projectId={projectId} connection={connection.data} />
      {live.status === 'unavailable' ? (
        <Banner tone="warning" title={L.UNAVAILABLE_TITLE}>
          {live.data && live.receivedAt
            ? L.UNAVAILABLE_SINCE(formatTimeWithSeconds(new Date(live.receivedAt).toISOString()))
            : L.UNAVAILABLE_NO_DATA}
        </Banner>
      ) : null}
      {analytics.isError ? (
        <InlineError
          noun="request times"
          onRetry={() => void analytics.refetch()}
          retrying={analytics.isFetching}
        />
      ) : null}
      {!data ? (
        analytics.isError || !skeleton ? null : (
          <SkeletonRows rows={6} label="Loading request times" />
        )
      ) : nothingYet ? (
        <section className={styles.empty} aria-labelledby="live-empty">
          <h2 id="live-empty">{L.EMPTY_TITLE}</h2>
          <p>{L.EMPTY_TEXT}</p>
          <ButtonLink to={paths.connection(projectId)} variant="primary">
            Connect
          </ButtonLink>
        </section>
      ) : (
        <>
          {phone ? (
            <div className={styles.selects} role="group" aria-label="Filters">
              <FilterSelect
                label="Period"
                value={period}
                options={PERIODS}
                onChange={(p) => update({ period: p as AnalyticsPeriod })}
              />
              <SourceSelect source={source} onChange={(s) => update({ source: s })} />
              {background ? <KindSelect kind={kind} onChange={(k) => update({ kind: k })} /> : null}
            </div>
          ) : null}
          <Tiles data={data} live={live} hrefFor={hrefFor} phone={phone} />
          {phone ? null : (
            <div className={styles.filters} role="group" aria-label="Filters">
              <label className={styles.search}>
                <Icon name="search" />
                <span className="visually-hidden">Search endpoints</span>
                <input type="search" placeholder="Search" value={q} onChange={(e) => setQ(e.target.value)} />
              </label>
              <SourceSelect source={source} onChange={(s) => update({ source: s })} />
              {background ? <KindSelect kind={kind} onChange={(k) => update({ kind: k })} /> : null}
              {named === null ? null : (
                <span className={styles.named}>
                  {`${formatShare(named)} of queries named`}
                  <InfoTip label="About named queries">{L.NAMED_HINT}</InfoTip>
                </span>
              )}
            </div>
          )}
          <div
            className={current ? styles.withPane : undefined}
            aria-busy={analytics.isFetching || undefined}
          >
            {data.endpoints.length === 0 ? (
              <EmptyState
                message={L.NO_REQUESTS}
                action={
                  <Button onClick={() => update({ period: 'all', source: 'ALL', kind: 'ALL' })}>
                    Show all requests
                  </Button>
                }
              />
            ) : visible.length === 0 ? (
              <EmptyState
                message={L.NO_MATCH}
                action={<Button onClick={() => setQ('')}>Clear search</Button>}
              />
            ) : phone ? (
              <EndpointList projectId={projectId} endpoints={visible} hrefFor={hrefFor} />
            ) : (
              <EndpointTable
                projectId={projectId}
                endpoints={visible}
                selected={current?.name ?? null}
                hrefFor={hrefFor}
                sort={filters.sort}
                order={filters.order}
                onSort={(sort: SortKey) =>
                  update({ sort, order: filters.sort === sort && filters.order === 'desc' ? 'asc' : 'desc' })
                }
              />
            )}
            {current ? (
              <aside className={styles.pane} aria-label="Endpoint details">
                <div className={styles.paneHead}>
                  <PaneTitle key={current.name} as="h2" name={current.name} />
                  <IconButton icon="x" label="Close details" onClick={close} />
                </div>
                <EndpointDetails
                  projectId={projectId}
                  endpoint={current}
                  analytics={series}
                  period={period}
                  source={source}
                />
              </aside>
            ) : null}
          </div>
        </>
      )}
    </>
  );
}

function SourceSelect({
  source,
  onChange,
}: {
  source: AnalyticsSource;
  onChange: (source: AnalyticsSource) => void;
}) {
  return (
    <FilterSelect
      label="Source"
      value={source}
      options={SOURCES}
      onChange={(s) => onChange(s as AnalyticsSource)}
    />
  );
}

/** Kind of work next to the source: requests or one kind of background work (ADR 0086). */
function KindSelect({ kind, onChange }: { kind: WorkKind; onChange: (kind: WorkKind) => void }) {
  return <FilterSelect label="Work" value={kind} options={KINDS} onChange={(k) => onChange(k as WorkKind)} />;
}

/** The endpoint's name takes the focus when its details open. */
function PaneTitle({ as: Heading, name }: { as: 'h1' | 'h2'; name: string }) {
  const title = useRef<HTMLHeadingElement>(null);
  useEffect(() => title.current?.focus({ preventScroll: true }), []);
  return (
    <Heading ref={title} tabIndex={-1} className={styles.paneTitle}>
      {name}
    </Heading>
  );
}

function Tiles({
  data,
  live,
  hrefFor,
  phone,
}: {
  data: EndpointAnalytics;
  live: LiveIngestState;
  hrefFor: (endpoint: string) => string;
  phone: boolean;
}) {
  const means = meansOf(data);
  const measured = data.measuredRequests > 0;
  const ends = extremes(data.endpoints);
  return (
    <div className={styles.tiles}>
      <section className={styles.averageTile} aria-label={L.AVERAGE(measured)}>
        <div className={styles.averageText}>
          <span className={styles.tileLabel}>
            {L.AVERAGE(measured)}
            <InfoTip label="About this time">
              {L.AVERAGE_HINT(measured)}
              {data.measuredRequests > 0 && data.measuredRequests < data.requests
                ? ` ${L.PARTLY_MEASURED(formatCount(data.measuredRequests), formatCount(data.requests))}`
                : null}
            </InfoTip>
          </span>
          <span className={styles.value}>{means ? ms(means.response ?? means.database) : '–'}</span>
          <span className={styles.note}>{means ? databaseShare(means) : null}</span>
        </div>
        <div className={styles.averageChart}>
          <Legend response={measured} />
          <ResponseChart
            data={data}
            label="Average response over the period, split into database and application time, and p95"
            width={480}
            height={84}
          />
        </div>
      </section>
      <EndTile label="Slowest" endpoint={ends?.slowest} hrefFor={hrefFor} />
      <EndTile label="Fastest" endpoint={ends?.fastest} hrefFor={hrefFor} />
      {phone ? null : <NowTile live={live} firstRequestAt={data.firstRequestAt} />}
    </div>
  );
}

function EndTile({
  label,
  endpoint: e,
  hrefFor,
}: {
  label: string;
  endpoint: EndpointTimes | undefined;
  hrefFor: (endpoint: string) => string;
}) {
  if (!e)
    return (
      <section className={styles.tile} aria-label={label}>
        <span className={styles.tileLabel}>{label}</span>
        <span className={styles.value}>–</span>
      </section>
    );
  const means = { response: e.meanResponseMs ?? null, database: e.meanDatabaseMs };
  return (
    <Link className={styles.tile} to={hrefFor(e.name)}>
      <span className={styles.tileLabel}>{label}</span>
      <span className={styles.value}>{ms(averageOf(e))}</span>
      <span className={styles.name}>{e.name}</span>
      <span className={styles.note}>
        {databaseShare(means) ?? (e.meanResponseMs == null ? 'Database time' : null)}
      </span>
    </Link>
  );
}

function NowTile({
  live,
  firstRequestAt,
}: {
  live: LiveIngestState;
  firstRequestAt: string | null | undefined;
}) {
  const d = live.data;
  // the age when the snapshot was made, by the server's clock, plus the time since it arrived here
  const elapsed = useElapsedSeconds(live.receivedAt ? new Date(live.receivedAt).toISOString() : null);
  const age = d?.lastReceivedAt
    ? Math.max(0, Math.round((Date.parse(d.generatedAt) - Date.parse(d.lastReceivedAt)) / 1000)) +
      Math.floor(elapsed)
    : null;
  return (
    <section className={styles.tile} aria-label="Now">
      <span className={styles.tileLabel}>
        Now
        {d ? (
          <InfoTip label="Received in total">
            {`${formatCount(d.totalStatements)} queries in ${formatCount(d.totalBatches)} batches received`}
            {firstRequestAt ? ` since ${formatDate(firstRequestAt)}` : null}
          </InfoTip>
        ) : null}
      </span>
      <span className={styles.value}>{d ? `${rate(d.requestsPerSecond)} / s` : '–'}</span>
      <span className={styles.unit}>requests</span>
      <span className={styles.note}>{age === null ? null : `Last data ${ago(age)}`}</span>
    </section>
  );
}

const ago = (seconds: number) =>
  seconds < 60
    ? `${seconds} s ago`
    : seconds < 3600
      ? `${Math.floor(seconds / 60)} min ago`
      : seconds < 86_400
        ? `${Math.floor(seconds / 3600)} h ago`
        : `${Math.floor(seconds / 86_400)} d ago`;
