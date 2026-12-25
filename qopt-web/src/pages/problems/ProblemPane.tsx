import { useCallback, useEffect, useRef, useState } from 'react';
import { useLocation, useNavigate, useParams, useSearchParams } from 'react-router';
import { ProblemStatusChip, ProblemTypeChip, useProblem } from '@/entities/problem';
import { useProjectId } from '@/entities/project';
import { AssistantPanel, useAssistantAvailable, type AssistantRequest } from '@/features/ask-assistant';
import { serverErrorReference } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { useDevice } from '@/shared/lib/device';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { useEscape } from '@/shared/lib/use-escape';
import { IconButton, InlineError, PageHeader, SkeletonBlock } from '@/shared/ui';
import { ProblemDetails } from '@/widgets/problem-details';
import styles from './ProblemsPage.module.css';

/** "Explain the top problem" (ADR 0051) opens a problem with this navigation state: the chat starts at once. */
export interface ProblemNavigationState {
  assistant?: boolean;
}

const assistantRequested = (state: unknown) => Boolean((state as ProblemNavigationState | null)?.assistant);

/**
 * SCR-06 as the detail pane of SCR-05: Esc or "Close details" returns focus to the row. The AI assistant opens in
 * place of the details (ADR 0051); "Back to the problem" returns to them.
 */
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
  const location = useLocation();
  const requested = assistantRequested(location.state);
  const assistant = useAssistantAvailable();
  const [chat, setChat] = useState<AssistantRequest | null>(requested ? {} : null);
  const hadChat = useRef(chat !== null);
  const query = params.toString() ? `?${params.toString()}` : '';
  const listHref = `${paths.problems(projectId)}${query}`;

  useEffect(() => {
    if (problem.data)
      pane.current?.querySelector<HTMLElement>('[data-pane-title]')?.focus({ preventScroll: true });
  }, [problem.data?.id]); // eslint-disable-line react-hooks/exhaustive-deps -- focus only when another problem opens

  // Another problem opens with its details, unless "Explain the top problem" asked for the chat.
  useEffect(() => setChat(requested ? {} : null), [id, requested]);

  // Back from the chat: focus returns to the problem title.
  useEffect(() => {
    if (hadChat.current && chat === null)
      pane.current?.querySelector<HTMLElement>('[data-pane-title]')?.focus({ preventScroll: true });
    hadChat.current = chat !== null;
  }, [chat]);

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
      data-assistant-open={chat && problem.data ? '' : undefined}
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
      {problem.data && chat && assistant.available ? (
        <AssistantPanel
          key={problem.data.id}
          open
          layout="inline"
          onClose={() => setChat(null)}
          projectId={projectId}
          problemId={problem.data.id}
          problemType={problem.data.type}
          question={chat.question}
          suggestionId={chat.suggestionId}
          maxLength={assistant.maxLength}
        />
      ) : problem.data ? (
        <ProblemDetails
          problem={problem.data}
          projectId={projectId}
          headingLevel={2}
          showChips={false}
          onAskAssistant={setChat}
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
  const autoOpenAssistant = assistantRequested(useLocation().state);
  const backHref = backTo.replace(/([?&])view=full&?/, '$1').replace(/[?&]$/, '');
  return (
    <div className={styles.fullPage}>
      <PageHeader
        breadcrumbs={[{ label: 'Problems', to: backHref }, { label: problem.data?.title ?? 'Problem' }]}
      />
      {problem.data ? (
        <ProblemDetails
          problem={problem.data}
          projectId={projectId}
          headingLevel={1}
          autoOpenAssistant={autoOpenAssistant}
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
    </div>
  );
}
