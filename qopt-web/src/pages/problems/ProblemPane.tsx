import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate, useParams, useSearchParams } from 'react-router';
import { useProblem } from '@/entities/problem';
import { useProjectId } from '@/entities/project';
import { AskAiButton, AssistantPanel, useAssistantAvailable } from '@/features/ask-assistant';
import { serverErrorReference, type ProblemDetail, type ProblemSummary } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { useDevice } from '@/shared/lib/device';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { useEscape } from '@/shared/lib/use-escape';
import { Icon, IconButton, InlineError, SkeletonBlock } from '@/shared/ui';
import { ProblemDetails } from '@/widgets/problem-details';
import styles from './ProblemsPage.module.css';

/** "Explain the top problem" (ADR 0051) opens a problem with this navigation state: the chat starts at once. */
export interface ProblemNavigationState {
  assistant?: boolean;
}

const assistantRequested = (state: unknown) => Boolean((state as ProblemNavigationState | null)?.assistant);

/**
 * The assistant of the open problem (ADR 0081, ADR 0083): closed until "Ask AI" is pressed; closing it returns focus
 * to the button. "Explain the top problem" opens it with the prepared question asked.
 */
function useProblemAssistant(problem: ProblemDetail | undefined, projectId: number) {
  const requested = assistantRequested(useLocation().state);
  const { available, maxLength } = useAssistantAvailable();
  const [begin, setBegin] = useState<'explain' | 'empty' | null>(requested ? 'explain' : null);
  const button = useRef<HTMLButtonElement>(null);
  const wasOpen = useRef(false);
  const id = problem?.id;

  // Another problem opens with its details, unless "Explain the top problem" asked for the chat.
  useEffect(() => setBegin(requested ? 'explain' : null), [id, requested]);

  const open = Boolean(available && problem && begin);
  useEffect(() => {
    if (wasOpen.current && !open) button.current?.focus();
    wasOpen.current = open;
  }, [open]);

  const close = useCallback(() => setBegin(null), []);
  return {
    open,
    close,
    button:
      available && problem && !open ? <AskAiButton ref={button} onClick={() => setBegin('empty')} /> : null,
    panel:
      open && problem ? (
        <AssistantPanel
          key={problem.id}
          layout="side"
          begin={begin ?? 'empty'}
          onClose={close}
          projectId={projectId}
          problemId={problem.id}
          problemType={problem.type}
          maxLength={maxLength}
        />
      ) : null,
  };
}

/** What stands in place of the details while they load or after an error. */
function Placeholder({ problem }: { problem: ReturnType<typeof useProblem> }) {
  const skeleton = useDelayedFlag(problem.isPending);
  if (problem.isError)
    return (
      <InlineError
        noun="problem"
        reference={serverErrorReference(problem.error)}
        onRetry={() => void problem.refetch()}
        retrying={problem.isFetching}
      />
    );
  return skeleton ? <SkeletonBlock lines={8} label="Loading the problem" /> : null;
}

/**
 * SCR-06 as the wide panel beside the short list (ADR 0081): Esc or "Close details" returns focus to the row. While
 * the assistant is open it takes the place of the list, so the details keep their width.
 */
export function ProblemPane() {
  const { problemId } = useParams();
  const id = Number(problemId);
  const projectId = useProjectId();
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const problem = useProblem(id);
  const device = useDevice();
  const pane = useRef<HTMLElement>(null);
  const assistant = useProblemAssistant(problem.data, projectId);
  const query = params.toString() ? `?${params.toString()}` : '';
  const listHref = `${paths.problems(projectId)}${query}`;

  useEffect(() => {
    if (!problem.data || !pane.current) return;
    pane.current.querySelector<HTMLElement>('[data-pane-title]')?.focus({ preventScroll: true });
    // The page scrolls, not the panel: another problem starts at its headline.
    if (pane.current.getBoundingClientRect().top < 0) pane.current.scrollIntoView({ block: 'start' });
  }, [problem.data?.id]); // eslint-disable-line react-hooks/exhaustive-deps -- only when another problem opens

  const close = useCallback(() => {
    void navigate(listHref);
    window.requestAnimationFrame(() =>
      document.querySelector<HTMLAnchorElement>(`tr[data-problem-id="${id}"] a`)?.focus(),
    );
  }, [navigate, listHref, id]);
  useEscape(true, assistant.open ? assistant.close : close);

  const closeButton = <IconButton icon="x" label="Close details" className={styles.close} onClick={close} />;
  return (
    <>
      <aside
        ref={pane}
        className={styles.pane}
        aria-label={problem.data ? `Details: ${problem.data.title}` : 'Problem details'}
      >
        {problem.data ? (
          <ProblemDetails
            problem={problem.data}
            projectId={projectId}
            headingLevel={2}
            actions={
              <>
                {assistant.button}
                {closeButton}
              </>
            }
            split={device.panes === 3 && !assistant.open}
          />
        ) : (
          <>
            <span className={styles.paneActions}>{closeButton}</span>
            <Placeholder problem={problem} />
          </>
        )}
      </aside>
      {assistant.panel ? (
        <div className={styles.assistant} data-assistant-open="">
          {assistant.panel}
        </div>
      ) : null}
    </>
  );
}

/**
 * SCR-06 as a full page: a phone, a tablet, 200% zoom or a direct link with view=full. Same content as the panel; the
 * first row leads back to the list and on to the next problem. On one pane the assistant takes the place of the
 * content.
 */
export function ProblemFullPage({
  problemId,
  projectId,
  backTo,
  siblings,
  hrefFor,
}: {
  problemId: number;
  projectId: number;
  backTo: string;
  /** The list the problem was opened from, in its order. */
  siblings: ProblemSummary[];
  hrefFor: (id: number) => string;
}) {
  const problem = useProblem(problemId);
  const device = useDevice();
  const assistant = useProblemAssistant(problem.data, projectId);
  const backHref = backTo.replace(/([?&])view=full&?/, '$1').replace(/[?&]$/, '');
  const index = siblings.findIndex((p) => p.id === problemId);
  const next = index < 0 || siblings.length < 2 ? null : siblings[(index + 1) % siblings.length];
  const beside = device.panes >= 2;
  return (
    <div className={styles.fullPage}>
      <div className={styles.fullTop}>
        <nav aria-label="Breadcrumb">
          <Link to={backHref} className={styles.back}>
            <Icon name="chevron-left" />
            Problems
          </Link>
        </nav>
        {next ? (
          <span className={styles.step}>
            <span>{`${index + 1} of ${siblings.length}`}</span>
            <Link
              to={hrefFor(next.id)}
              aria-label="Next problem"
              title="Next problem"
              className={styles.next}
            >
              <Icon name="chevron-right" />
            </Link>
          </span>
        ) : null}
      </div>
      <div className={assistant.panel && beside ? styles.fullBeside : undefined}>
        {assistant.panel && !beside ? null : (
          <div className={styles.fullBody}>
            {problem.data ? (
              <ProblemDetails
                problem={problem.data}
                projectId={projectId}
                headingLevel={1}
                below={assistant.button}
              />
            ) : (
              <Placeholder problem={problem} />
            )}
          </div>
        )}
        {assistant.panel ? (
          <div className={styles.assistant} data-assistant-open="">
            {beside ? null : <h1 className="visually-hidden">{problem.data?.title}</h1>}
            {assistant.panel}
          </div>
        ) : null}
      </div>
    </div>
  );
}
