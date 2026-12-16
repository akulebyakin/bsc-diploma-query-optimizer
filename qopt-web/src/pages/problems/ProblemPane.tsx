import { useCallback, useEffect, useRef } from 'react';
import { useNavigate, useParams, useSearchParams } from 'react-router';
import { ProblemStatusChip, ProblemTypeChip, useProblem } from '@/entities/problem';
import { useProjectId } from '@/entities/project';
import { AskAssistantButton } from '@/features/ask-assistant';
import { serverErrorReference } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { useDevice } from '@/shared/lib/device';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { useEscape } from '@/shared/lib/use-escape';
import { IconButton, InlineError, PageHeader, SkeletonBlock } from '@/shared/ui';
import { ProblemDetails } from '@/widgets/problem-details';
import styles from './ProblemsPage.module.css';

/** SCR-06 as the detail pane of SCR-05: Esc or "Close details" returns focus to the row. */
export function ProblemPane() {
  const { problemId } = useParams();
  const id = Number(problemId);
  const projectId = useProjectId();
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const problem = useProblem(id);
  const device = useDevice();
  const skeleton = useDelayedFlag(problem.isPending);
  const pane = useRef<HTMLElement>(null);
  const query = params.toString() ? `?${params.toString()}` : '';
  const listHref = `${paths.problems(projectId)}${query}`;

  useEffect(() => {
    if (problem.data)
      pane.current?.querySelector<HTMLElement>('[data-pane-title]')?.focus({ preventScroll: true });
  }, [problem.data?.id]); // eslint-disable-line react-hooks/exhaustive-deps -- focus only when another problem opens

  const close = useCallback(() => {
    void navigate(listHref);
    window.requestAnimationFrame(() =>
      document.querySelector<HTMLAnchorElement>(`tr[data-problem-id="${id}"] a`)?.focus(),
    );
  }, [navigate, listHref, id]);
  useEscape(true, close);

  return (
    <aside
      ref={pane}
      className={styles.pane}
      aria-label={problem.data ? `Details: ${problem.data.title}` : 'Problem details'}
    >
      <div className={styles.paneActions}>
        {problem.data ? (
          <span className={styles.paneChips}>
            <ProblemTypeChip type={problem.data.type} />
            <ProblemStatusChip status={problem.data.status} />
          </span>
        ) : (
          <span />
        )}
        <span>
          {problem.data ? (
            <AskAssistantButton
              projectId={projectId}
              problemId={problem.data.id}
              problemType={problem.data.type}
              iconOnly
            />
          ) : null}
          <IconButton
            icon="external-link"
            label="Open full page"
            onClick={() =>
              void navigate(
                `${paths.problem(projectId, id)}?${new URLSearchParams([...params.entries(), ['view', 'full']]).toString()}`,
              )
            }
          />
          <IconButton icon="x" label="Close details" onClick={close} />
        </span>
      </div>
      {problem.data ? (
        <ProblemDetails
          problem={problem.data}
          projectId={projectId}
          headingLevel={2}
          showChips={false}
          showAssistant={false}
          split={device.panes === 3}
        />
      ) : problem.isError ? (
        <InlineError
          noun="problem"
          reference={serverErrorReference(problem.error)}
          onRetry={() => void problem.refetch()}
          retrying={problem.isFetching}
        />
      ) : skeleton ? (
        <SkeletonBlock lines={8} label="Loading the problem" />
      ) : null}
    </aside>
  );
}

/** SCR-06 as a full page: direct link, narrow window or 200% zoom. Same content as the pane, plus breadcrumb and h1. */
export function ProblemFullPage({
  problemId,
  projectId,
  backTo,
}: {
  problemId: number;
  projectId: number;
  backTo: string;
}) {
  const problem = useProblem(problemId);
  const skeleton = useDelayedFlag(problem.isPending);
  const backHref = backTo.replace(/([?&])view=full&?/, '$1').replace(/[?&]$/, '');
  return (
    <div className={styles.fullPage}>
      <PageHeader
        breadcrumbs={[{ label: 'Problems', to: backHref }, { label: problem.data?.title ?? 'Problem' }]}
      />
      {problem.data ? (
        <ProblemDetails problem={problem.data} projectId={projectId} headingLevel={1} />
      ) : problem.isError ? (
        <InlineError
          noun="problem"
          reference={serverErrorReference(problem.error)}
          onRetry={() => void problem.refetch()}
          retrying={problem.isFetching}
        />
      ) : skeleton ? (
        <SkeletonBlock lines={8} label="Loading the problem" />
      ) : null}
    </div>
  );
}
