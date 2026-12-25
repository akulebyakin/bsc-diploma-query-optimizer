import { ProblemStatusChip, ProblemTypeChip } from '@/entities/problem';
import { AskAssistantButton, type AssistantRequest } from '@/features/ask-assistant';
import { Link } from 'react-router';
import type { ProblemDetail } from '@/shared/api';
import { I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatCount, formatShare } from '@/shared/lib/format';
import { Banner, CodeBlock } from '@/shared/ui';
import { RequestStrip } from './RequestStrip';
import { SuggestionCard } from './SuggestionCard';
import { TraceCompare } from './TraceCompare';
import styles from './ProblemDetails.module.css';

interface Props {
  problem: ProblemDetail;
  projectId: number;
  /** Heading level of the title: h1 on the full page, h2 in the pane (one h1 per page). */
  headingLevel: 1 | 2;
  /** The pane shows the chips in its own header row (Figma SCR-05 selected). */
  showChips?: boolean;
  /** Shows "Explain with AI assistant" and its offered questions under the title (ADR 0051). */
  showAssistant?: boolean;
  /** The pane opens the chat in place of these details; without it the chat is a dialog. */
  onAskAssistant?: (request: AssistantRequest) => void;
  /** Opens the assistant at once ("Explain the top problem" on a narrow screen). */
  autoOpenAssistant?: boolean;
  /** Ultrawide screens (ADR 0014): the suggestions get their own column next to the details. */
  split?: boolean;
}

/** The check's advice (ADR 0050): what to change, shown above the query. */
const advice = (p: ProblemDetail) => p.facts.find((f) => f.name === 'advice')?.value;

/** Checks of a setting or of the schema: no query causes them, so none is shown (issue 18 of the system test). */
const WITHOUT_QUERY: ProblemDetail['type'][] = ['OPEN_SESSION_IN_VIEW', 'DUPLICATE_INDEX'];

/** SCR-06 content: the same blocks and order in the pane and on the full page. */
export function ProblemDetails({
  problem: p,
  projectId,
  headingLevel,
  showChips = true,
  showAssistant = true,
  onAskAssistant,
  autoOpenAssistant = false,
  split = false,
}: Props) {
  const Title = headingLevel === 1 ? 'h1' : 'h2';
  // Sections are one level below the title, cards two (no skipped levels, WCAG 1.3.1).
  const Section = headingLevel === 1 ? 'h2' : 'h3';
  const hasQuery = !WITHOUT_QUERY.includes(p.type);
  return (
    <div className={split ? styles.split : styles.details}>
      <div className={split ? styles.details : styles.contents}>
        <div className={styles.head}>
          {showChips ? (
            <span className={styles.chips}>
              <ProblemTypeChip type={p.type} />
              {p.status === 'OPEN' ? null : <ProblemStatusChip status={p.status} />}
            </span>
          ) : null}
          <Title
            className={styles.title}
            tabIndex={-1}
            data-page-title={headingLevel === 1 ? true : undefined}
            data-pane-title
          >
            {p.title}
          </Title>
          {p.endpoint ? <code className={styles.endpoint}>{p.endpoint}</code> : null}
        </div>

        <dl className={styles.numbers}>
          {p.nPlusOne ? (
            <div>
              <dt>repeat</dt>
              <dd>
                {p.nPlusOne.repeated}
                {p.nPlusOne.queriesInRequest > 0 ? (
                  <span className={styles.of}>{` / ${p.nPlusOne.queriesInRequest}`}</span>
                ) : null}
              </dd>
            </div>
          ) : null}
          {p.fullScan ? (
            <>
              <div>
                <dt>rows in {p.fullScan.table}</dt>
                <dd>{formatCount(p.fullScan.tableRows)}</dd>
              </div>
              <div>
                <dt>estimated rows</dt>
                <dd>{formatCount(p.fullScan.planRows)}</dd>
              </div>
            </>
          ) : null}
          <div>
            <dt>of time</dt>
            <dd>
              {p.shareOfTime === null ? (
                <span className={styles.unknown}>Not measured</span>
              ) : (
                formatShare(p.shareOfTime)
              )}
            </dd>
          </div>
          {p.fullScan ? null : (
            <div>
              <dt>calls</dt>
              <dd>{formatCount(p.calls)}</dd>
            </div>
          )}
        </dl>

        {p.sameQuery.length > 0 ? (
          <div className={styles.sameQuery}>
            <span>Same query:</span>
            <ul>
              {p.sameQuery.map((other) => (
                <li key={other.id}>
                  <Link to={paths.problem(projectId, other.id)}>{other.title}</Link>
                  {other.likelyCause ? <span className={styles.cause}> likely cause</span> : null}
                </li>
              ))}
            </ul>
          </div>
        ) : null}

        {p.nPlusOne && p.nPlusOne.sequence.length > 0 ? (
          <RequestStrip sequence={p.nPlusOne.sequence} />
        ) : null}

        {showAssistant ? (
          <span className={styles.assistant}>
            <AskAssistantButton
              projectId={projectId}
              problemId={p.id}
              problemType={p.type}
              onOpen={onAskAssistant && ((question) => onAskAssistant({ question }))}
              autoOpen={autoOpenAssistant}
            />
          </span>
        ) : null}

        {p.facts.length > 0 ? (
          <dl className={styles.facts}>
            {p.facts
              .filter((f) => f.name !== 'advice' && f.name !== 'no_suggestion_reason')
              .map((f) => (
                <div key={f.name}>
                  <dt>{f.label}</dt>
                  <dd>{f.unit ? `${f.value} ${f.unit}` : f.value}</dd>
                </div>
              ))}
          </dl>
        ) : null}
        {advice(p) ? <Banner tone="info">{advice(p)}</Banner> : null}
        {p.trace ? <TraceCompare trace={p.trace} headingLevel={headingLevel === 1 ? 2 : 3} /> : null}

        {hasQuery || p.callPath.length > 0 ? (
          <div className={styles.code}>
            {hasQuery ? (
              <CodeBlock label={p.nPlusOne ? 'Repeated query' : 'Query'} code={p.query} highlight hideLabel />
            ) : null}
            {p.callPath.length > 0 ? (
              <CodeBlock
                label="Place in code"
                className={styles.callPath}
                code={p.callPath
                  .map((frame, i) => `${i === 0 ? '' : `${'  '.repeat(i - 1)}└ `}${frame}`)
                  .join('\n')}
                highlight
                hideLabel
              />
            ) : null}
          </div>
        ) : null}

        {p.fullScan?.plan ? (
          <details className={styles.plan}>
            <summary>Show execution plan</summary>
            <CodeBlock label="Execution plan" code={p.fullScan.plan} />
          </details>
        ) : null}
      </div>
      <section className={styles.suggestions} aria-labelledby={`suggestions-${p.id}`}>
        <Section id={`suggestions-${p.id}`}>Suggestions</Section>
        {p.suggestions.length === 0 ? (
          <Banner tone="info">{I.I05(p.noSuggestionReason ?? 'no rule matches this query')}</Banner>
        ) : (
          p.suggestions.map((s, i) => (
            <SuggestionCard
              key={s.id}
              suggestion={s}
              projectId={projectId}
              problemId={p.id}
              onExplain={onAskAssistant && (() => onAskAssistant({ suggestionId: s.id }))}
              primary={i === 0}
              headingLevel={headingLevel === 1 ? 3 : 4}
            />
          ))
        )}
      </section>
    </div>
  );
}
