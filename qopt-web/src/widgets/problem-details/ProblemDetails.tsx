import { AddToPlanButton } from '@/features/plan-fix';
import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { ProblemStatusChip, ProblemTypeChip } from '@/entities/problem';
import type { ProblemDetail } from '@/shared/api';
import { I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { Banner } from '@/shared/ui';
import { CodePath } from './CodePath';
import { HowBad } from './HowBad';
import { factText, headline } from './model';
import { RawNumbers } from './RawNumbers';
import { Section } from './Section';
import { SuggestionCard } from './SuggestionCard';
import { TopQueries } from './TopQueries';
import { TraceCompare } from './TraceCompare';
import styles from './ProblemDetails.module.css';

interface Props {
  problem: ProblemDetail;
  projectId: number;
  /** Heading level of the title: h1 on the full page, h2 in the pane (one h1 per page). */
  headingLevel: 1 | 2;
  /** At the end of the first row: "Ask AI" and "Close details" of the pane. */
  actions?: ReactNode;
  /** Under the headline: "Ask AI" on a phone. */
  below?: ReactNode;
  /** Ultrawide screens (ADR 0014): the fixes get their own column next to the details. */
  split?: boolean;
}

/**
 * SCR-06 content, the same blocks and order in the pane and on the full page (ADR 0081): the problem in one sentence,
 * how bad it is, where it comes from or how to fix it, where in the code, and the raw numbers closed at the end.
 */
export function ProblemDetails({
  problem: p,
  projectId,
  headingLevel,
  actions,
  below,
  split = false,
}: Props) {
  const Title = headingLevel === 1 ? 'h1' : 'h2';
  // Sections are one level below the title, cards two (no skipped levels, WCAG 1.3.1).
  const level = headingLevel === 1 ? 2 : 3;
  const advice = factText(p, 'advice');
  const addAdvice = (
    <span>
      <AddToPlanButton projectId={projectId} problemId={p.id} title={p.title} />
    </span>
  );
  // A chatty request is fixed query by query: its fixes stand in the rows of "Where they come from".
  const fixes =
    p.type === 'CHATTY_REQUEST' && p.suggestions.length === 0 ? (
      p.topQueries.some((q) => q.problem ?? q.suggestion) || !advice ? null : (
        <Section title="How to fix it" level={level}>
          <p>{advice}</p>
          {addAdvice}
        </Section>
      )
    ) : (
      <Section
        title="How to fix it"
        info={
          p.suggestions.length > 0
            ? 'A fix is tested on a copy of your database, your data is not changed.'
            : undefined
        }
        level={level}
      >
        {advice ? <p>{advice}</p> : null}
        {p.suggestions.length === 0 ? (
          <>
            <Banner tone="info">{I.I05(p.noSuggestionReason ?? 'no rule matches this query')}</Banner>
            {addAdvice}
          </>
        ) : (
          p.suggestions.map((s) => (
            <SuggestionCard
              key={s.id}
              suggestion={s}
              projectId={projectId}
              problemId={p.id}
              headingLevel={headingLevel === 1 ? 3 : 4}
            />
          ))
        )}
      </Section>
    );
  const aside = split && fixes !== null;
  return (
    <div className={styles.details}>
      <header className={styles.head}>
        <div className={styles.headRow}>
          <ProblemTypeChip type={p.type} />
          {p.status === 'OPEN' ? null : <ProblemStatusChip status={p.status} />}
          {p.endpoint ? <code className={styles.endpoint}>{p.endpoint}</code> : null}
          {actions ? <span className={styles.actions}>{actions}</span> : null}
        </div>
        <Title
          className={styles.title}
          tabIndex={-1}
          data-page-title={headingLevel === 1 ? true : undefined}
          data-pane-title
        >
          {headline(p)}
        </Title>
        {below}
      </header>
      <div className={aside ? styles.split : styles.contents}>
        <div className={aside ? styles.column : styles.contents}>
          <HowBad problem={p} level={level} />
          <TopQueries problem={p} projectId={projectId} level={level} />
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
          {aside ? null : fixes}
          {p.trace ? <TraceCompare trace={p.trace} headingLevel={level} /> : null}
          {p.callPath.length > 0 ? (
            <Section title="Where in the code" level={level}>
              <CodePath frames={p.callPath} />
            </Section>
          ) : null}
          <RawNumbers problem={p} />
        </div>
        {aside ? <div className={styles.column}>{fixes}</div> : null}
      </div>
    </div>
  );
}
