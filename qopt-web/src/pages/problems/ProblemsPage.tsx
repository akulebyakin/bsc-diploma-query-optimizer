import { useCallback, useEffect, useMemo, useRef } from 'react';
import { Link, Navigate, Outlet, useNavigate, useParams, useSearchParams } from 'react-router';
import {
  applyProblemFilters,
  hasActiveFilters,
  partsOf,
  useEndpoints,
  useProblems,
  withoutGroups,
  type ProblemFilters,
} from '@/entities/problem';
import { placeOf, useFixPlan } from '@/entities/fix-plan';
import { ConnectionBanner, useConnection, useProjectId } from '@/entities/project';
import { FilterBar, StatusTabs, useProblemFilters } from '@/features/filter-problems';
import type { ProblemSummary } from '@/shared/api';
import { E, I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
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
  SkeletonRows,
} from '@/shared/ui';
import { ProblemsTable } from '@/widgets/problems-table';
import { ListNext } from './ListNext';
import { useFixCell } from './useFixCell';
import { ProblemFullPage } from './ProblemPane';
import { RejectedList } from './RejectedList';
import { SetupSteps } from './SetupSteps';
import styles from './ProblemsPage.module.css';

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
  // No tab for the catalogue of problem types on a phone (ADR 0084): it opens from here.
  const phone = device.navigation === 'tab-bar' || device.navigation === 'icon-row';
  const { filters, update, clear, search } = useProblemFilters();
  const connection = useConnection(projectId);
  const problems = useProblems(projectId, filters.period);
  const plan = useFixPlan(projectId);
  const fixes = plan.data?.fixes;
  // The analysis knows whether a problem is still found, the plan whether its fix waits or works.
  const tabOf = useCallback((p: ProblemSummary) => placeOf(fixes, p), [fixes]);
  const endpoints = useEndpoints(projectId);
  const fixFor = useFixCell(projectId);
  const skeleton = useDelayedFlag(problems.isPending);
  const selectedId = problemId ? Number(problemId) : null;
  // A fixed problem is opened from the page "Fixed", so nothing stands beside it (ADR 0110).
  const fromFixed = filters.status === 'NOT_DETECTED';
  const fullPage = selectedId !== null && (!wide || fromFixed || params.get('view') === 'full');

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
    () => applyProblemFilters(problems.data?.items ?? [], filters, tabOf),
    [problems.data, filters, tabOf],
  );
  const listed = useMemo(() => withoutGroups(visible), [visible]);
  const groupNote = useCallback(
    (group: ProblemSummary, here: number) => {
      const elsewhere = partsOf(group, problems.data?.items ?? []).length - partsOf(group, visible).length;
      const all = here + elsewhere;
      return here === all ? `${all} ${all === 1 ? 'problem' : 'problems'}` : `${here} of ${all} problems`;
    },
    [problems.data, visible],
  );
  // Counts for the status segments: every other filter applies, so the numbers match what a click shows.
  // A filter change keeps focus on the filter (3.2.2); the new number of rows is announced instead (4.1.3).
  const filterKey = [...filters.endpoint, filters.type, filters.status, filters.period, filters.q].join('|');
  const announcedKey = useRef<string | null>(null);
  useEffect(() => {
    if (!problems.data) return;
    if (announcedKey.current !== null && announcedKey.current !== filterKey)
      announce(`${listed.length} ${listed.length === 1 ? 'problem' : 'problems'} shown.`);
    announcedKey.current = filterKey;
  }, [filterKey, listed.length, problems.data]);

  const counts = useMemo(() => {
    const items = problems.data?.items;
    if (!items) return undefined;
    const count = (status: ProblemFilters['status']) =>
      withoutGroups(applyProblemFilters(items, { ...filters, status }, tabOf)).length;
    return {
      OPEN: count('OPEN'),
      IN_PLAN: count('IN_PLAN'),
      NOT_DETECTED: count('NOT_DETECTED'),
      WONT_FIX: count('WONT_FIX'),
      ALL: count('ALL'),
    };
  }, [problems.data, filters, tabOf]);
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
        backTo={fromFixed ? paths.fixed(projectId) : `${paths.problems(projectId)}${query}`}
        backLabel={fromFixed ? 'Fixed' : 'Problems'}
        siblings={listed}
        hrefFor={hrefFor}
      />
    );

  // Links from before the page "Fixed".
  if (fromFixed) return <Navigate to={paths.fixed(projectId)} replace />;

  const data = problems.data;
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
  } else if (filters.status === 'WONT_FIX' && selectedId === null) {
    body = <RejectedList items={visible} hrefFor={hrefFor} />;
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
        fixFor={fixFor}
        groupNote={groupNote}
      />
    );
  }

  const paneOpen = selectedId !== null;
  const statusTabs = (
    <StatusTabs value={filters.status} counts={counts} onChange={(status) => update({ status })} />
  );
  return (
    <>
      {/* Everything above the data in one row (ADR 0100). */}
      <header className={styles.head}>
        <h1 tabIndex={-1} data-page-title>
          Problems
        </h1>
        {phone ? (
          <Link to={paths.problemTypes} className={styles.types}>
            Problem types
            <Icon name="chevron-right" />
          </Link>
        ) : null}
        <FilterBar
          filters={filters}
          endpoints={endpoints.data ?? []}
          onChange={update}
          onClear={clear}
          start={statusTabs}
        />
      </header>
      <ConnectionBanner projectId={projectId} connection={connection.data} />
      {data && !paneOpen ? <SetupSteps projectId={projectId} connected={data.hasQueries} /> : null}
      {data?.hasQueries && !paneOpen && (filters.status === 'OPEN' || filters.status === 'IN_PLAN') ? (
        <ListNext
          projectId={projectId}
          items={listed}
          planned={filters.status === 'IN_PLAN'}
          hrefFor={hrefFor}
        />
      ) : null}
      {data?.fullScanSkipped && !paneOpen ? (
        <Banner tone="info">
          {I.I03} <Link to={paths.snapshots(projectId)}>Open Database copies</Link>
        </Banner>
      ) : null}
      {problems.isError && data ? (
        <InlineError noun="problems" onRetry={() => void problems.refetch()} retrying={problems.isFetching} />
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
