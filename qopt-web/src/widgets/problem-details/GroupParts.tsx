import { Link } from 'react-router';
import type { ProblemPlace } from '@/entities/fix-plan';
import { problemTypes } from '@/entities/problem';
import { can, useCurrentUser } from '@/entities/session';
import { useSuggestions } from '@/entities/suggestion';
import { usePlanFix } from '@/features/plan-fix';
import { paths } from '@/shared/config/routes';
import { formatQueries } from '@/shared/lib/format';
import { Button, ButtonLink, Chip, Icon, toneColor, type ChipTone, type IconName } from '@/shared/ui';
import styles from './FixChooser.module.css';
import type { GroupPart } from './useGroup';

const STATE: Record<ProblemPlace, { label: string; tone: ChipTone; icon: IconName }> = {
  OPEN: { label: 'Not in the plan', tone: 'neutral', icon: 'circle' },
  IN_PLAN: { label: 'In the plan', tone: 'success', icon: 'check' },
  NOT_DETECTED: { label: 'Fixed', tone: 'success', icon: 'circle-check' },
  WONT_FIX: { label: 'Rejected', tone: 'neutral', icon: 'minus' },
};

/** A request with too many queries has no fix of its own: the problems that cause them are fixed (ADR 0110). */
export function GroupParts({
  parts,
  total,
  rest,
  projectId,
  search,
  level,
}: {
  parts: GroupPart[];
  total: number;
  rest: number;
  projectId: number;
  search: string;
  level: 2 | 3;
}) {
  const Heading = level === 2 ? 'h2' : 'h3';
  const toFix = parts.filter((x) => x.place !== 'WONT_FIX').length;
  const planned = parts.filter((x) => x.place === 'IN_PLAN').length;
  return (
    <section className={styles.block}>
      <Heading>{`To fix this, fix ${toFix} ${toFix === 1 ? 'problem' : 'problems'}`}</Heading>
      <ul className={styles.parts}>
        {parts.map((x) => (
          <Part key={x.id} part={x} total={total} projectId={projectId} search={search} />
        ))}
        {rest > 0 ? (
          <li>
            <span className={styles.muted}>Other queries, no problem found</span>
            <span className={styles.muted}>{`${rest} of ${formatQueries(total)} queries`}</span>
          </li>
        ) : null}
      </ul>
      {planned > 0 ? (
        <ButtonLink
          to={paths.fixPlan(projectId)}
          variant={planned === toFix ? 'primary' : 'secondary'}
          className={styles.openPlan}
        >
          Open Fix plan
        </ButtonLink>
      ) : null}
    </section>
  );
}

function Part({
  part: x,
  total,
  projectId,
  search,
}: {
  part: GroupPart;
  total: number;
  projectId: number;
  search: string;
}) {
  const type = problemTypes[x.type];
  const href = `${paths.problem(projectId, x.id)}${search}`;
  return (
    <li>
      <span className={styles.part}>
        <span className={styles.partIcon} style={{ color: toneColor(type.tone) }} title={type.long}>
          <Icon name={type.icon} />
        </span>
        <Link to={href}>{x.title}</Link>
      </span>
      <span className={styles.muted}>
        {x.queries === null
          ? 'same queries'
          : `${formatQueries(x.queries)} of ${formatQueries(total)} queries`}
      </span>
      <Chip {...STATE[x.place]} />
      <PartButton part={x} projectId={projectId} href={href} />
    </li>
  );
}

/** What can be done with the problem now: one fix joins the plan from here, of several one is chosen first. */
function PartButton({ part: x, projectId, href }: { part: GroupPart; projectId: number; href: string }) {
  const add = usePlanFix(projectId);
  const mayPlan = can(useCurrentUser(), 'verify');
  const suggestions = useSuggestions(projectId);
  const own = (suggestions.data ?? []).filter((s) => s.problemIds.includes(x.id));
  if (x.place !== 'OPEN' || !mayPlan) return null;
  if (own.length > 1)
    return (
      <ButtonLink to={href} variant="primary" aria-label={`Choose a fix for ${x.title}`}>
        Choose a fix
      </ButtonLink>
    );
  return (
    <Button
      variant="success"
      icon="list-checks"
      aria-label={`Add to plan: ${x.title}`}
      loading={add.isPending}
      disabled={!suggestions.data}
      onClick={() => add.mutate({ problemId: x.id, suggestion: own[0] })}
    >
      Add to plan
    </Button>
  );
}
