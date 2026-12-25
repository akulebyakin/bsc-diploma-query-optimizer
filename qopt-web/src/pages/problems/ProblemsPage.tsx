import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { Link, Outlet, useNavigate, useParams, useSearchParams } from 'react-router';
import {
  applyProblemFilters,
  hasActiveFilters,
  useEndpoints,
  useProblems,
  type ProblemFilters,
} from '@/entities/problem';
import { ConnectionBadge, useConnection, useProject, useProjectId } from '@/entities/project';
import { ExplainTopButton } from '@/features/ask-assistant';
import { FilterBar, StatusTabs, useProblemFilters } from '@/features/filter-problems';
import { E, I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatAgo } from '@/shared/lib/format';
import { useDevice } from '@/shared/lib/device';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  announce,
  Banner,
  Button,
  ButtonLink,
  EmptyState,
  Icon,
  InlineError,
  PageHeader,
  SkeletonRows,
} from '@/shared/ui';
import { ProblemsOverview } from '@/widgets/problems-overview';
import { ProblemsTable } from '@/widgets/problems-table';
import { ProblemFullPage, type ProblemNavigationState } from './ProblemPane';
import { SetupSteps } from './SetupSteps';
import styles from './ProblemsPage.module.css';

/** Short period names of the header and the Calls column (ADR 0061). */
const PERIOD_SHORT: Record<ProblemFilters['period'], string> = {
  '24h': '24 h',
  '7d': '7 days',
  '30d': '30 days',
};

/** "6 open, 24 h": what the list beside an open problem holds. */
const LISTED: Record<ProblemFilters['status'], string> = {
  OPEN: 'open',
  NOT_DETECTED: 'no longer found',
  ALL: 'in total',
};

/** SCR-05 Problems: "what is slow and where in the code" in one view; details in a pane when there is room (D19). */
export function ProblemsPage() {
  const projectId = useProjectId();
  const { problemId } = useParams();
  const [params] = useSearchParams();
  const navigate = useNavigate();
  // Panes from useDevice (ADR 0014): 1 = list, then the problem as a full page; 2 = list and detail pane
  // (desktop, unfolded foldable); 3 = list, details and suggestions side by side (ultrawide).
  const device = useDevice();
  const wide = device.panes >= 2;
  // No sixth tab for the catalogue of problem types on a phone (ADR 0084): it opens from here.
  const phone = device.navigation === 'tab-bar' || device.navigation === 'icon-row';
  const { filters, update, clear, search } = useProblemFilters();
  const project = useProject(projectId);
  const connection = useConnection(projectId);
  const problems = useProblems(projectId, filters.period);
  const endpoints = useEndpoints(projectId);
  const skeleton = useDelayedFlag(problems.isPending);
  const selectedId = problemId ? Number(problemId) : null;
  const fullPage = selectedId !== null && (!wide || params.get('view') === 'full');

  useEffect(() => {
    document.title = 'Problems - Query Optimizer';
  }, []);

  // The short row of an open problem and its row in the full list are different elements, so the focus that the closed
  // problem leaves behind returns to its row once the full list is there (2.4.3).
  const lastOpen = useRef<number | null>(null);
  useEffect(() => {
    if (selectedId === null && lastOpen.current !== null && document.activeElement === document.body)
      document.querySelector<HTMLAnchorElement>(`tr[data-problem-id="${lastOpen.current}"] a`)?.focus();
    lastOpen.current = selectedId;
  }, [selectedId]);

  // Memoized: filtering and sorting run only when the data or the filters change, not on every pane update.
  const visible = useMemo(
    () => applyProblemFilters(problems.data?.items ?? [], filters),
    [problems.data, filters],
  );
  // Counts for the status segments: every other filter applies, so the numbers match what a click shows.
  // A filter change keeps focus on the filter (3.2.2); the new number of rows is announced instead (4.1.3).
  const filterKey = [filters.endpoint, filters.type, filters.status, filters.period, filters.q].join('|');
  const announcedKey = useRef<string | null>(null);
  useEffect(() => {
    if (!problems.data) return;
    if (announcedKey.current !== null && announcedKey.current !== filterKey)
      announce(`${visible.length} ${visible.length === 1 ? 'problem' : 'problems'} shown.`);
    announcedKey.current = filterKey;
  }, [filterKey, visible.length, problems.data]);

  const counts = useMemo(() => {
    const items = problems.data?.items;
    if (!items) return undefined;
    const count = (status: ProblemFilters['status']) =>
      applyProblemFilters(items, { ...filters, status }).length;
    return { OPEN: count('OPEN'), NOT_DETECTED: count('NOT_DETECTED'), ALL: count('ALL') };
  }, [problems.data, filters]);
  // With a problem open the filters wait behind their button, unless they are what made this list (ADR 0081).
  const [filtersOpen, setFiltersOpen] = useState(() => hasActiveFilters(filters));
  const query = search ? `?${search}` : '';
  const hrefFor = useCallback((id: number) => `${paths.problem(projectId, id)}${query}`, [projectId, query]);
  const open = useCallback((id: number) => void navigate(hrefFor(id)), [navigate, hrefFor]);
  const onSort = useCallback(
    (sort: ProblemFilters['sort']) =>
      update({ sort, order: filters.sort === sort && filters.order === 'desc' ? 'asc' : 'desc' }),
    [filters.sort, filters.order, update],
  );

  if (fullPage)
    return (
      <ProblemFullPage
        problemId={selectedId}
        projectId={projectId}
        backTo={`${paths.problems(projectId)}${query}`}
        siblings={visible}
        hrefFor={hrefFor}
      />
    );

  const data = problems.data;
  const top = visible[0];
  const explainTop = top
    ? () => void navigate(hrefFor(top.id), { state: { assistant: true } satisfies ProblemNavigationState })
    : undefined;
  let body;
  if (problems.isError && !data) {
    body = (
      <InlineError noun="problems" onRetry={() => void problems.refetch()} retrying={problems.isFetching} />
    );
  } else if (!data) {
    body = skeleton ? <SkeletonRows rows={5} label="Loading problems" /> : null;
  } else if (!data.hasQueries) {
    body = (
      <EmptyState
        message={E.E03}
        action={
          <ButtonLink to={paths.connection(projectId)} variant="primary">
            Open connection steps
          </ButtonLink>
        }
      />
    );
  } else if (visible.length === 0 && hasActiveFilters(filters)) {
    body = <EmptyState message={E.E04} action={<Button onClick={clear}>Clear filters</Button>} />;
  } else if (visible.length === 0) {
    // The default period is 24 hours; an older detection is only one choice away, so offer the widest period.
    body = (
      <EmptyState
        message={E.E05}
        action={
          filters.period === '30d' ? undefined : (
            <Button onClick={() => update({ period: '30d' })}>Show the last 30 days</Button>
          )
        }
      />
    );
  } else {
    body = (
      <ProblemsTable
        items={visible}
        selectedId={selectedId}
        compact={selectedId !== null}
        showStatus={filters.status === 'ALL'}
        sort={filters.sort}
        order={filters.order}
        hrefFor={hrefFor}
        onOpen={open}
        onSort={onSort}
        periodLabel={PERIOD_SHORT[filters.period]}
      />
    );
  }

  const state = connection.data?.state;
  const lastContact = connection.data?.lastDataAt ?? connection.data?.lastSeenAt;
  const connectionBanner =
    state === 'SILENT' || state === 'REJECTED' ? (
      <Banner
        tone={state === 'REJECTED' ? 'error' : 'warning'}
        action={
          <ButtonLink to={paths.connection(projectId)} variant="secondary">
            Check
          </ButtonLink>
        }
      >
        {state === 'REJECTED'
          ? 'Wrong key: the application sends the old access key.'
          : `The application is not connected${lastContact ? `, last contact ${formatAgo(lastContact)}` : ''}.`}
      </Banner>
    ) : null;

  const paneOpen = selectedId !== null;
  const showFilters = !paneOpen || filtersOpen;
  const statusTabs = (
    <StatusTabs value={filters.status} counts={counts} onChange={(status) => update({ status })} />
  );
  return (
    <>
      <PageHeader
        title="Problems"
        meta={
          state && !paneOpen ? <ConnectionBadge state={state} to={paths.connection(projectId)} /> : undefined
        }
        subtitle={
          paneOpen
            ? data
              ? `${visible.length} ${LISTED[filters.status]}, ${PERIOD_SHORT[filters.period]}`
              : undefined
            : [project.data?.name, PERIOD_SHORT[filters.period]].filter(Boolean).join(' · ')
        }
        actions={
          paneOpen ? (
            <Button
              className={styles.filters}
              aria-expanded={filtersOpen}
              aria-controls="problem-filters"
              onClick={() => setFiltersOpen((open) => !open)}
            >
              Filters
            </Button>
          ) : (
            statusTabs
          )
        }
      />
      {phone ? (
        <Link to={paths.problemTypes} className={styles.types}>
          <Icon name="list" />
          Problem types
          <Icon name="chevron-right" />
        </Link>
      ) : null}
      {connectionBanner}
      {data && !paneOpen ? <SetupSteps projectId={projectId} connected={data.hasQueries} /> : null}
      {data?.hasQueries && !paneOpen ? (
        <ProblemsOverview projectId={projectId} items={data.items} period={filters.period} />
      ) : null}
      {data?.fullScanSkipped && !paneOpen ? (
        <Banner tone="info">
          {I.I03} <Link to={paths.snapshots(projectId)}>Open Database copies</Link>
        </Banner>
      ) : null}
      {problems.isError && data ? (
        <InlineError noun="problems" onRetry={() => void problems.refetch()} retrying={problems.isFetching} />
      ) : null}
      {showFilters ? (
        <div id="problem-filters" className={styles.filterArea}>
          {paneOpen ? statusTabs : null}
          <FilterBar
            filters={filters}
            endpoints={endpoints.data ?? []}
            onChange={update}
            onClear={clear}
            end={data?.hasQueries && !paneOpen ? <ExplainTopButton onExplainTop={explainTop} /> : null}
          />
        </div>
      ) : null}
      <div
        className={paneOpen ? styles.withPane : undefined}
        data-panes={paneOpen ? device.panes : undefined}
        data-fold={paneOpen && device.foldable ? '' : undefined}
        aria-busy={problems.isFetching || undefined}
      >
        <div className={styles.list}>{body}</div>
        <Outlet />
      </div>
    </>
  );
}
