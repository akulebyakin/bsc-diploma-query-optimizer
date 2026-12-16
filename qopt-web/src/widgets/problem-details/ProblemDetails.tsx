import { ProblemStatusChip, ProblemTypeChip } from '@/entities/problem';
import { AskAssistantButton } from '@/features/ask-assistant';
import type { ProblemDetail } from '@/shared/api';
import { I } from '@/shared/config/messages';
import { formatCount } from '@/shared/lib/format';
import { Banner, CodeBlock } from '@/shared/ui';
import { RequestStrip } from './RequestStrip';
import { SuggestionCard } from './SuggestionCard';
import styles from './ProblemDetails.module.css';

interface Props {
  problem: ProblemDetail;
  projectId: number;
  /** Heading level of the title: h1 on the full page, h2 in the pane (one h1 per page). */
  headingLevel: 1 | 2;
  /** The pane shows the chips in its own header row (Figma SCR-05 selected). */
  showChips?: boolean;
  /** Ultrawide screens (ADR 0014): the suggestions get their own column next to the details. */
  split?: boolean;
}

/** The check's advice (ADR 0050): what to change, shown above the query. */
const advice = (p: ProblemDetail) => p.facts.find((f) => f.name === 'advice')?.value;

/** SCR-06 content: the same blocks and order in the pane and on the full page. */
export function ProblemDetails({
  problem: p,
  projectId,
  headingLevel,
  showChips = true,
  split = false,
}: Props) {
  const Title = headingLevel === 1 ? 'h1' : 'h2';
  // Sections are one level below the title, cards two (no skipped levels, WCAG 1.3.1).
  const Section = headingLevel === 1 ? 'h2' : 'h3';
  return (
    <div className={split ? styles.split : styles.details}>
      <div className={split ? styles.details : styles.contents}>
        <div className={styles.head}>
          {showChips ? (
            <span className={styles.chips}>
              <ProblemTypeChip type={p.type} />
              <ProblemStatusChip status={p.status} />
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
          <span className={styles.assistant}>
            <AskAssistantButton projectId={projectId} problemId={p.id} problemType={p.type} />
          </span>
        </div>

        {p.nPlusOne ? (
          <>
            <dl className={styles.numbers}>
              <div>
                <dt>repeated queries</dt>
                <dd>{p.nPlusOne.repeated}</dd>
              </div>
              <div>
                <dt>queries in the request</dt>
                <dd>{p.nPlusOne.queriesInRequest}</dd>
              </div>
              <div>
                <dt>detection threshold</dt>
                <dd>{p.nPlusOne.threshold}</dd>
              </div>
            </dl>
            <RequestStrip sequence={p.nPlusOne.sequence} />
          </>
        ) : null}

        {p.fullScan ? (
          <>
            <dl className={styles.numbers}>
              <div>
                <dt>table</dt>
                <dd className={styles.small}>{p.fullScan.table}</dd>
              </div>
              <div>
                <dt>rows in the table (about)</dt>
                <dd>{formatCount(p.fullScan.tableRows)}</dd>
              </div>
              <div>
                <dt>rows returned (about)</dt>
                <dd>{formatCount(p.fullScan.planRows)}</dd>
              </div>
            </dl>
          </>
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

        <CodeBlock label={p.nPlusOne ? 'Repeated query' : 'Query'} code={p.query} />
        <CodeBlock
          label="Place in code"
          code={p.callPath
            .map((frame, i) => `${i === 0 ? '' : `${'  '.repeat(i - 1)}└ `}${frame}`)
            .join('\n')}
        />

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
              primary={i === 0}
              headingLevel={headingLevel === 1 ? 3 : 4}
            />
          ))
        )}
      </section>
    </div>
  );
}
