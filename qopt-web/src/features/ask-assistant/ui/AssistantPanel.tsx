import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react';
import {
  isApiError,
  type AssistantConversation,
  type AssistantMessage,
  type FeedbackRequest,
  type ProblemType,
  type SendMessageRequest,
} from '@/shared/api';
import { useCurrentUser } from '@/entities/session';
import { env } from '@/shared/config/env';
import { cx } from '@/shared/lib/cx';
import { formatDateTime } from '@/shared/lib/format';
import { Banner, Button, Dialog, Icon, InfoTip, TextArea } from '@/shared/ui';
import { useCreateConversation, useFeedback, useOpenConversation, useSendMessage } from '../api/assistant';
import {
  forgetConversation,
  latestAbout,
  readHistory,
  rememberConversation,
  type HistoryEntry,
} from '../model/history';
import { A, assistantErrorText, isRetryable, preferredLanguage, textLength } from '../model/messages';
import { useDictation } from '../model/useDictation';
import { AnswerText } from './AnswerText';
import styles from './AssistantPanel.module.css';
import { DictationButton } from './DictationButton';
import ai from './ai.module.css';

interface Props {
  open: boolean;
  onClose: () => void;
  projectId: number;
  problemId: number;
  /** Chooses the prepared question about the problem; not needed with a suggestion. */
  problemType?: ProblemType;
  /** Explain this suggestion of the problem instead of the problem (ADR 0068). */
  suggestionId?: number;
  /** Longest message the server accepts (AssistantInfo.maxMessageLength). */
  maxLength: number;
  /** A question to send as typed text instead of the prepared one (the offered questions, ADR 0051). */
  question?: string;
  /** In place of the problem details in the detail pane (ADR 0051) instead of a dialog; onClose goes back. */
  inline?: boolean;
}

/** The step that failed, so "Try again" repeats exactly it. */
type Failed = { error: unknown; retry: (() => void) | null };

/** The mock API of the static demo answers 503: there is no model to ask, so "Try again" would not help. */
const staticDemo = (error: unknown) =>
  env.useMockApi && isApiError(error) && error.code === 'ASSISTANT_UNAVAILABLE';

const template = (type: ProblemType | undefined): NonNullable<SendMessageRequest['template']> => {
  if (type === 'N_PLUS_ONE') return 'EXPLAIN_N_PLUS_ONE';
  if (type === 'FULL_SCAN') return 'EXPLAIN_FULL_SCAN';
  return 'EXPLAIN_CHECK';
};

const question = (type: ProblemType | undefined) => {
  if (type === 'N_PLUS_ONE') return 'Explain this N+1 problem.';
  if (type === 'FULL_SCAN') return 'Explain this full table scan.';
  return 'Explain this problem.';
};

/**
 * Chat with the query tuning assistant about one problem (ADR 0046). Opening it continues the last conversation about
 * the problem that this browser remembers and that the server still keeps (ADR 0052); otherwise it starts a
 * conversation pinned to the problem and asks the prepared question for its type. The user can then type follow-up
 * questions, start a new conversation or open an earlier one from the history. Answers are
 * shown with their Markdown formatted (never as HTML), each with the label "Generated, not tested" and its sources. The
 * static demo has no model: its mock answers 503 and the panel says the assistant is unavailable there.
 */
export function AssistantPanel({
  open,
  onClose,
  projectId,
  problemId,
  problemType,
  suggestionId,
  maxLength,
  question: firstQuestion,
  inline = false,
}: Props) {
  const create = useCreateConversation(projectId);
  const load = useOpenConversation();
  const send = useSendMessage();
  const feedback = useFeedback();
  const userId = useCurrentUser()?.id;
  const [history, setHistory] = useState<HistoryEntry[]>(() =>
    userId === undefined ? [] : readHistory(userId, projectId),
  );
  const [showHistory, setShowHistory] = useState(false);
  const [conversation, setConversation] = useState<AssistantConversation | null>(null);
  const [messages, setMessages] = useState<AssistantMessage[]>([]);
  const [pendingQuestion, setPendingQuestion] = useState<string | null>(null);
  const [failed, setFailed] = useState<Failed | null>(null);
  const [text, setText] = useState('');
  const [inputError, setInputError] = useState<string | undefined>();
  const dictation = useDictation(text, setText);
  const started = useRef(false);
  const end = useRef<HTMLDivElement>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const busy = create.isPending || send.isPending || load.isPending;

  function ask(c: AssistantConversation, body: SendMessageRequest, shown: string) {
    setFailed(null);
    setPendingQuestion(shown);
    send.mutate(
      { conversationId: c.id, body },
      {
        onSuccess: (exchange) => {
          setPendingQuestion(null);
          setMessages((m) => [...m, exchange.question, exchange.answer]);
          if (body.text !== undefined) setText('');
          if (userId !== undefined)
            setHistory(
              rememberConversation(userId, projectId, {
                id: c.id,
                problemId: c.problemId,
                title: shown,
                updatedAt: exchange.answer.createdAt,
              }),
            );
        },
        onError: (error) => {
          setPendingQuestion(null);
          setFailed({ error, retry: isRetryable(error) ? () => ask(c, body, shown) : null });
        },
      },
    );
  }

  function explain(c: AssistantConversation) {
    const language = preferredLanguage();
    if (suggestionId === undefined)
      ask(c, { template: template(problemType), language }, question(problemType));
    else ask(c, { template: 'EXPLAIN_SUGGESTION', suggestionId, language }, 'Explain this suggestion.');
  }

  /** The offered question, the suggestion to explain or, in a new conversation, the prepared question. */
  function askFirst(c: AssistantConversation) {
    if (firstQuestion) ask(c, { text: firstQuestion }, firstQuestion);
    else explain(c);
  }

  function start(explainNow: boolean) {
    setFailed(null);
    setShowHistory(false);
    setMessages([]);
    setConversation(null);
    create.mutate(problemId, {
      onSuccess: (c) => {
        setConversation(c);
        if (explainNow) askFirst(c);
      },
      onError: (error) => setFailed({ error, retry: () => start(explainNow) }),
    });
  }

  /**
   * Shows an earlier conversation with its messages. `opening`: it is the one the panel opened with, so the offered
   * question or suggestion is asked in it, and a conversation the server no longer keeps is replaced by a new one.
   */
  function resume(id: string, opening: boolean) {
    setFailed(null);
    setShowHistory(false);
    load.mutate(id, {
      onSuccess: (c) => {
        setConversation(c);
        setMessages(c.messages);
        if (opening && (firstQuestion || suggestionId !== undefined)) askFirst(c);
      },
      onError: (error) => {
        if (isApiError(error) && error.code === 'NOT_FOUND') {
          if (userId !== undefined) setHistory(forgetConversation(userId, projectId, id));
          if (opening) return start(true);
        }
        setFailed({ error, retry: isRetryable(error) ? () => resume(id, opening) : null });
      },
    });
  }

  useEffect(() => {
    if (open && !started.current) {
      started.current = true;
      const previous = userId === undefined ? undefined : latestAbout(userId, projectId, problemId);
      if (previous) resume(previous.id, true);
      else start(true);
    }
    // Starts once per opening of the panel; start() is stable enough for that.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  useEffect(() => {
    if (inline) heading.current?.focus({ preventScroll: true });
  }, [inline]);

  useEffect(() => {
    const node = end.current;
    if (node && 'scrollIntoView' in node) node.scrollIntoView({ block: 'end' });
  }, [messages.length, pendingQuestion]);

  function submit(event?: FormEvent) {
    event?.preventDefault();
    if (!conversation || busy) return;
    const question = text.trim();
    if (!question) return setInputError(A.EMPTY);
    const length = textLength(question);
    if (length > maxLength) return setInputError(A.TOO_LONG(maxLength, length));
    setInputError(undefined);
    dictation.cancel();
    ask(conversation, { text: question }, question);
  }

  function onKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && (event.ctrlKey || event.metaKey)) submit();
  }

  function rate(message: AssistantMessage, rating: FeedbackRequest['rating']) {
    if (!conversation) return;
    feedback.mutate(
      { conversationId: conversation.id, messageId: message.id, rating },
      {
        onSuccess: (rated) => setMessages((m) => m.map((x) => (x.id === rated.id ? rated : x))),
        onError: (error) => setFailed({ error, retry: null }),
      },
    );
  }

  const close = () => {
    started.current = false;
    setShowHistory(false);
    onClose();
  };
  const historyButton = (
    <Button
      variant={inline ? 'ghost' : undefined}
      aria-expanded={showHistory}
      onClick={() => setShowHistory((s) => !s)}
      disabled={busy}
    >
      {showHistory ? 'Back to the conversation' : `History (${history.length})`}
    </Button>
  );
  const historyList = (
    <nav className={styles.history} aria-label="Conversation history">
      <p className={styles.intro}>
        Earlier conversations <InfoTip label="About the history">{A.HISTORY_INTRO}</InfoTip>
      </p>
      {history.length === 0 ? (
        <p className={styles.note}>{A.HISTORY_EMPTY}</p>
      ) : (
        <ul className={styles.historyList}>
          {history.map((e) => (
            <li key={e.id}>
              <button
                type="button"
                className={styles.historyItem}
                aria-current={e.id === conversation?.id ? 'true' : undefined}
                onClick={() => resume(e.id, false)}
              >
                <span className={styles.historyTitle}>{e.title}</span>
                <span className={styles.note}>
                  {e.problemId === null ? 'Project' : `Problem #${e.problemId}`}
                  {e.problemId === problemId ? ' (this problem)' : ''} · {formatDateTime(e.updatedAt)}
                </span>
              </button>
            </li>
          ))}
        </ul>
      )}
    </nav>
  );
  const chat = (
    <>
      <p className={styles.intro}>
        <span className={styles.label}>{A.LABEL}</span> <InfoTip label="About the answers">{A.INTRO}</InfoTip>
      </p>
      <div
        className={cx(styles.log, inline && styles.inlineLog)}
        role="log"
        aria-label="Conversation"
        aria-live="polite"
      >
        {messages.map((m) => (
          <Message key={m.id} message={m} onRate={(r) => rate(m, r)} rating={feedback.isPending} />
        ))}
        {pendingQuestion ? (
          <>
            <div className={styles.question}>
              <p className={styles.who}>You</p>
              <p className={styles.text}>{pendingQuestion}</p>
            </div>
            <p className={styles.working} role="status">
              <span className={styles.dots} aria-hidden="true" />
              {A.WORKING}
            </p>
          </>
        ) : null}
        {load.isPending ? (
          <p className={styles.working} role="status">
            <span className={styles.dots} aria-hidden="true" />
            Loading the conversation…
          </p>
        ) : null}
        {create.isPending ? (
          <p className={styles.working} role="status">
            <span className={styles.dots} aria-hidden="true" />
            Starting the conversation…
          </p>
        ) : null}
        <div ref={end} />
      </div>
      {failed ? (
        <Banner
          tone={staticDemo(failed.error) ? 'info' : 'error'}
          action={
            failed.retry && !staticDemo(failed.error) ? (
              <Button onClick={failed.retry} loading={busy}>
                Try again
              </Button>
            ) : undefined
          }
        >
          {assistantErrorText(failed.error, env.useMockApi)}
        </Banner>
      ) : null}
      {conversation && messages.length === 0 && !busy && !failed ? (
        <Button onClick={() => explain(conversation)}>
          {suggestionId === undefined ? 'Explain this problem' : 'Explain this suggestion'}
        </Button>
      ) : null}
      <form className={styles.form} onSubmit={submit} noValidate>
        <TextArea
          label="Your question"
          hint="Ask about this problem, its suggestions or their verification. Ctrl+Enter sends."
          value={text}
          rows={3}
          counterMax={maxLength}
          counterValue={textLength(text)}
          error={inputError ?? dictation.error ?? undefined}
          disabled={!conversation}
          onChange={(e) => {
            setText(e.target.value);
            if (inputError) setInputError(undefined);
          }}
          onKeyDown={onKeyDown}
        />
        <div className={styles.actions}>
          {dictation.supported ? (
            <DictationButton
              listening={dictation.listening}
              disabled={!conversation}
              onStart={dictation.start}
              onStop={dictation.stop}
            />
          ) : null}
          <Button type="submit" variant="primary" loading={send.isPending} disabled={!conversation}>
            Send
          </Button>
        </div>
      </form>
    </>
  );
  const content = showHistory ? historyList : chat;

  if (inline)
    return (
      <section className={styles.inline} aria-labelledby="assistant-inline-title">
        <div className={styles.inlineHead}>
          <Button variant="ghost" onClick={close}>
            {A.BACK}
          </Button>
          <span className={styles.inlineActions}>
            {historyButton}
            <Button variant="ghost" onClick={() => start(false)} disabled={busy}>
              New conversation
            </Button>
          </span>
        </div>
        <h2 className={styles.inlineTitle} id="assistant-inline-title" tabIndex={-1} ref={heading}>
          <Icon name="sparkles" size={20} className={styles.inlineIcon} />
          <span className={ai.text}>{A.TITLE}</span>
        </h2>
        {content}
      </section>
    );

  return (
    <Dialog
      open={open}
      title={A.TITLE}
      size="wide"
      onClose={close}
      footer={
        <>
          {historyButton}
          <Button onClick={() => start(false)} disabled={busy}>
            New conversation
          </Button>
          <Button onClick={close}>Close</Button>
        </>
      }
    >
      {content}
    </Dialog>
  );
}

function Message({
  message: m,
  onRate,
  rating,
}: {
  message: AssistantMessage;
  onRate: (rating: FeedbackRequest['rating']) => void;
  rating: boolean;
}) {
  if (m.role === 'USER') {
    return (
      <div className={styles.question} lang={m.language.toLowerCase()}>
        <p className={styles.who}>You</p>
        <p className={styles.text}>{m.text}</p>
      </div>
    );
  }
  const s = m.sources;
  return (
    <article className={styles.answer} lang={m.language.toLowerCase()} aria-label="Answer of the assistant">
      <p className={styles.who}>
        Assistant <span className={styles.label}>{m.label ?? A.LABEL}</span>
      </p>
      <AnswerText text={m.text} />
      {m.changesData ? (
        <Banner tone="warning">{A.CHANGES_DATA}</Banner>
      ) : m.containsSql ? (
        <p className={styles.note}>{A.SQL_ADVICE}</p>
      ) : null}
      {s ? (
        <p className={styles.sources}>
          {s.refs.length ? `Read: ${s.refs.join(', ')}. ` : 'Read no platform data. '}
          {s.tools.length ? `Tools: ${s.tools.join(', ')}. ` : ''}
          Model: {s.model}
          {s.fallbackUsed ? ' (fallback)' : ''}.
        </p>
      ) : null}
      <div className={styles.rate} role="group" aria-label="Rate this answer">
        <Button aria-pressed={m.feedback === 'UP'} disabled={rating} onClick={() => onRate('UP')}>
          Helpful
        </Button>
        <Button aria-pressed={m.feedback === 'DOWN'} disabled={rating} onClick={() => onRate('DOWN')}>
          Not helpful
        </Button>
      </div>
    </article>
  );
}
