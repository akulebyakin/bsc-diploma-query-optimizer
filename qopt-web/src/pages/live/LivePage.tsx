import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link, useNavigate } from 'react-router';
import {
  CONNECTION,
  ConnectionBadge,
  ConnectionBanner,
  useConnection,
  useEndpointAnalytics,
  useQueryStatistics,
  useLiveIngest,
  useProjectId,
  type AnalyticsPeriod,
  type AnalyticsSource,
  type QuerySort,
} from '@/entities/project';
import { L } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatTimeWithSeconds } from '@/shared/lib/format';
import { useDevice } from '@/shared/lib/device';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { useEscape } from '@/shared/lib/use-escape';
import {
  Banner,
  Button,
  ButtonLink,
  EmptyState,
  FilterSelect,
  Icon,
  IconButton,
  InlineError,
  PageHeader,
  SegmentedControl,
  SkeletonRows,
} from '@/shared/ui';
import { EndpointDetails } from './EndpointDetails';
import { EndpointList, EndpointTable } from './EndpointTable';
import { visibleEndpoints, type SortKey } from './figures';
import { OriginFilter } from './OriginFilter';
import { originOf } from './origins';
import { QueryList } from './QueryList';
import { QueryStream } from './QueryStream';
import { useLiveFilters, type LiveView } from './useLiveFilters';
import styles from './LivePage.module.css';
import monitor from './Monitor.module.css';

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
const VIEWS: { value: LiveView; label: string }[] = [
  { value: 'queries', label: 'Queries' },
  { value: 'endpoints', label: 'Endpoints' },
];
const ORDERS: { value: QuerySort; label: string }[] = [
  { value: 'TIME', label: 'Most time' },
  { value: 'SLOWEST', label: 'Slowest' },
  { value: 'FREQUENT', label: 'Most frequent' },
];

const rate = (perSecond: number) =>
  perSecond === 0 ? '0' : perSecond >= 1 ? perSecond.toFixed(1) : perSecond.toFixed(2);

/** "Live": the queries as they run, by what runs them (ADR 0112), and the times of the endpoints (ADR 0076). */
export function LivePage() {
  const projectId = useProjectId();
  const navigate = useNavigate();
  const connection = useConnection(projectId);
  const live = useLiveIngest(projectId);
  const { filters, update, hrefFor } = useLiveFilters();
  const [q, setQ] = useState('');
  const device = useDevice();
  const phone = device.widthClass === 'mobile' || device.widthClass === 'watch';
  const { period, source, origin, view, endpoint: selected } = filters;
  const endpointsShown = view === 'endpoints';
  const statistics = useQueryStatistics(
    projectId,
    { period, source, origin, sort: filters.by },
    { batches: live.data?.totalBatches },
  );
  const analytics = useEndpointAnalytics(
    projectId,
    { period, source, kind: 'ALL' },
    { enabled: endpointsShown },
  );
  const details = useEndpointAnalytics(
    projectId,
    { period, source, kind: 'ALL', endpoint: selected ?? '' },
    { enabled: selected !== null },
  );
  const skeleton = useDelayedFlag(statistics.isPending);
  const data = statistics.data;
  const endpoints = useMemo(
    () => (analytics.data?.endpoints ?? []).filter((e) => origin === null || originOf(e) === origin),
    [analytics.data, origin],
  );

  useEffect(() => {
    document.title = 'Live - Query Optimizer';
  }, []);

  const visible = useMemo(
    () => visibleEndpoints(endpoints, { q, sort: filters.sort, order: filters.order }),
    [endpoints, q, filters.sort, filters.order],
  );
  const current = selected === null ? undefined : analytics.data?.endpoints.find((e) => e.name === selected);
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
  const nothingYet = state === 'WAITING' && data?.total.executions === 0;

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
      {statistics.isError ? (
        <InlineError
          noun="queries"
          onRetry={() => void statistics.refetch()}
          retrying={statistics.isFetching}
        />
      ) : null}
      {!data ? (
        statistics.isError || !skeleton ? null : (
          <SkeletonRows rows={6} label="Loading queries" />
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
          <div className={monitor.bar} role="group" aria-label="Filters">
            <OriginFilter
              value={origin}
              present={data.origins.map((o) => o.origin)}
              onChange={(o) => update({ origin: o, endpoint: null, view })}
            />
            {phone ? (
              <FilterSelect
                label="Period"
                value={period}
                options={PERIODS}
                onChange={(p) => update({ period: p as AnalyticsPeriod })}
              />
            ) : null}
            <SourceSelect source={source} onChange={(s) => update({ source: s })} />
          </div>
          <QueryStream data={data} origin={origin} receivedAt={statistics.dataUpdatedAt} />
          <div className={monitor.head}>
            <SegmentedControl
              legend="List"
              name="live-view"
              value={view}
              options={VIEWS}
              onChange={(v) => update({ view: v, endpoint: null })}
              hideLegend
            />
            {endpointsShown ? (
              phone ? null : (
                <label className={styles.search}>
                  <Icon name="search" />
                  <span className="visually-hidden">Search endpoints</span>
                  <input
                    type="search"
                    placeholder="Search"
                    value={q}
                    onChange={(e) => setQ(e.target.value)}
                  />
                </label>
              )
            ) : (
              <FilterSelect
                label="Order"
                value={filters.by}
                options={ORDERS}
                onChange={(by) => update({ by: by as QuerySort })}
              />
            )}
          </div>
          {endpointsShown ? (
            <>
              {analytics.isError ? (
                <InlineError
                  noun="request times"
                  onRetry={() => void analytics.refetch()}
                  retrying={analytics.isFetching}
                />
              ) : null}
              <div
                className={current ? styles.withPane : undefined}
                aria-busy={analytics.isFetching || undefined}
              >
                {!analytics.data ? null : endpoints.length === 0 ? (
                  <EmptyState
                    message={L.NO_REQUESTS}
                    action={
                      <Button onClick={() => update({ period: 'all', source: 'ALL', origin: null })}>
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
                      update({
                        sort,
                        order: filters.sort === sort && filters.order === 'desc' ? 'asc' : 'desc',
                      })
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
          ) : (
            <section className={monitor.card} aria-label="Queries">
              <QueryList
                key={`${origin} ${filters.by} ${period} ${source}`}
                projectId={projectId}
                data={data}
                sort={filters.by}
                hrefFor={hrefFor}
              />
            </section>
          )}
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
