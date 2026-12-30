import { useEffect, useRef, type ReactNode } from 'react';
import { Link } from 'react-router';
import { isPartType, ProblemStatusChip, ProblemTypeChip } from '@/entities/problem';
import { fixedBy, FixPath, lostFix, pathStep, plannedFor, useFixPlan } from '@/entities/fix-plan';
import type { ProblemDetail } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { Icon, InfoTip } from '@/shared/ui';
import { CodePlace } from './CodePlace';
import { FixChooser } from './FixChooser';
import { FixedCard } from './FixedCard';
import { GroupParts } from './GroupParts';
import { HowBad } from './HowBad';
import { headline } from './model';
import { RawNumbers } from './RawNumbers';
import { TraceCompare } from './TraceCompare';
import { useGroup } from './useGroup';
import styles from './ProblemDetails.module.css';

/** Why it happens, in one sentence. */
const WHY: Partial<Record<ProblemDetail['type'], string>> = {
  N_PLUS_ONE: 'The code loads a list first and then asks the database again for every item in it.',
  FULL_SCAN: 'There is no index for this condition, so PostgreSQL has to check every row.',
  CHATTY_REQUEST: 'The time goes into many small trips to the database.',
  UNBOUNDED_RESULT: 'The query has no limit, so it loads more as the table grows.',
};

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
  // The button that changes the status leaves with it; the focus goes to the headline instead of the page (2.4.3).
  const title = useRef<HTMLHeadingElement>(null);
  const shown = useRef({ id: p.id, status: p.status });
  useEffect(() => {
    const changed = shown.current.id === p.id && shown.current.status !== p.status;
    shown.current = { id: p.id, status: p.status };
    if (changed && document.activeElement === document.body) title.current?.focus();
  }, [p.id, p.status]);
  const plan = useFixPlan(projectId);
  const planned = plannedFor(plan.data?.fixes, p.id);
  const left = planned || p.status === 'WONT_FIX' ? undefined : plan.data?.fixes;
  const back = lostFix(left, p.id);
  const fixed = back ?? fixedBy(left, p);
  const { group, parts, total, rest, search } = useGroup(p, projectId);
  // The group and its problems are linked as such; what is left are findings that one fix may solve together.
  const related = p.sameQuery.filter(
    (other) =>
      !(isPartType(p.type) && other.type === 'CHATTY_REQUEST') &&
      !(p.type === 'CHATTY_REQUEST' && isPartType(other.type)),
  );
  const fixes =
    parts.length > 0 ? (
      <GroupParts
        parts={parts}
        total={total}
        rest={rest}
        projectId={projectId}
        search={search}
        level={level}
      />
    ) : fixed ? (
      <FixedCard fix={fixed} projectId={projectId} level={level} />
    ) : (
      <FixChooser problem={p} projectId={projectId} level={level} />
    );
  const noTest = p.suggestions.length === 0 || p.suggestions.every((s) => s.changesData);
  return (
    <div className={styles.details}>
      <header className={styles.head}>
        {group ? (
          <Link to={`${paths.problem(projectId, group.id)}${search}`} className={styles.group}>
            <Icon name="chevron-left" />
            <span>
              Part of: <b>{group.title}</b>
            </span>
          </Link>
        ) : null}
        <div className={styles.headRow}>
          <ProblemTypeChip type={p.type} />
          {p.status === 'NOT_DETECTED' ? <ProblemStatusChip status={p.status} /> : null}
          {p.endpoint ? <code className={styles.endpoint}>{p.endpoint}</code> : null}
          {actions ? <span className={styles.actions}>{actions}</span> : null}
        </div>
        <div className={styles.titleRow}>
          <Title
            ref={title}
            className={styles.title}
            tabIndex={-1}
            data-page-title={headingLevel === 1 ? true : undefined}
            data-pane-title
          >
            {fixed && !back
              ? headline(p).replace(' runs ', ' ran ').replace(' reads ', ' read ').replace(' are ', ' were ')
              : headline(p)}
          </Title>
          {WHY[p.type] ? <InfoTip label="Why it happens">{WHY[p.type]}</InfoTip> : null}
        </div>
        {actions ? null : <div className={styles.below}>{below}</div>}
      </header>
      {p.status === 'WONT_FIX' || parts.length > 0 || fixed ? null : (
        <FixPath now={p.status === 'NOT_DETECTED' ? 5 : pathStep(planned)} noTest={noTest} />
      )}
      <div className={split ? styles.split : styles.contents}>
        <div className={split ? styles.column : styles.contents}>
          {fixed ? fixes : null}
          {fixed ? null : <HowBad problem={p} />}
          {related.length > 0 ? (
            <div className={styles.sameQuery}>
              <span className={styles.relatedTitle}>
                Related problems{' '}
                <InfoTip>They have the same cause, so one fix may solve them together.</InfoTip>
              </span>
              <ul>
                {related.map((other) => (
                  <li key={other.id}>
                    <Link to={`${paths.problem(projectId, other.id)}${search}`}>{other.title}</Link>
                  </li>
                ))}
              </ul>
            </div>
          ) : null}
          {split || fixed ? null : fixes}
          <div className={styles.more}>
            {p.callPath.length > 0 ? <CodePlace problemId={p.id} frames={p.callPath} level={level} /> : null}
            {p.trace && !fixed ? <TraceCompare trace={p.trace} /> : null}
            <RawNumbers problem={p} />
          </div>
        </div>
        {split ? <div className={styles.column}>{fixes}</div> : null}
      </div>
    </div>
  );
}
