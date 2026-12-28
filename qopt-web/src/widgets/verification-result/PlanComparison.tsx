import {
  comparePlans,
  hasActualTime,
  nodeTitle,
  parsePlan,
  type ComparedNode,
  type NodeMark,
} from '@/entities/verification';
import type { PlanPair } from '@/shared/api';
import { Chip, CodeBlock, CodeLine, type ChipTone, type IconName } from '@/shared/ui';
import styles from './VerificationResult.module.css';

const marks: Record<NodeMark, { label: string; tone: ChipTone; icon: IconName } | null> = {
  same: null,
  changed: { label: 'Changed', tone: 'warning', icon: 'arrow-up-down' },
  'only-before': { label: 'Only before', tone: 'danger', icon: 'minus' },
  'only-after': { label: 'Only after', tone: 'success', icon: 'plus' },
};

const cost = (v: number | undefined) => (v === undefined ? '?' : v.toFixed(2));

function estimates(c: ComparedNode): string {
  const n = c.node;
  const parts = [`cost ${cost(n.startupCost)}..${cost(n.totalCost)}`, `${n.rows ?? '?'} rows (estimated)`];
  if (n.actualTotalTimeMs !== undefined) {
    parts.push(`actual ${n.actualTotalTimeMs.toFixed(3)} ms`);
    if (n.actualRows !== undefined) parts.push(`${n.actualRows} rows`);
    if (n.loops !== undefined && n.loops > 1) parts.push(`${n.loops} loops`);
  }
  if (n.sharedHit !== undefined || n.sharedRead !== undefined) {
    parts.push(`buffers ${n.sharedHit ?? 0} hit, ${n.sharedRead ?? 0} read`);
  }
  return parts.join(' · ');
}

function Node({ c }: { c: ComparedNode }) {
  const mark = marks[c.mark];
  return (
    <li className={styles.planNode} data-mark={c.mark}>
      <div className={styles.planNodeHead}>
        <span className={styles.planNodeTitle}>{nodeTitle(c.node)}</span>
        {mark ? <Chip label={mark.label} tone={mark.tone} icon={mark.icon} /> : null}
        {c.estimateChanged ? <span className={styles.planNodeNote}>estimate changed</span> : null}
      </div>
      <div className={styles.planNodeMeta}>{estimates(c)}</div>
      {c.node.conditions.length ? (
        <dl className={styles.planConditions}>
          {c.node.conditions.map((k) => (
            <div key={k.name}>
              <dt>{k.name}</dt>
              <dd>{k.value}</dd>
            </div>
          ))}
        </dl>
      ) : null}
      {c.children.length ? (
        <ul>
          {c.children.map((child, i) => (
            <Node key={i} c={child} />
          ))}
        </ul>
      ) : null}
    </li>
  );
}

function Side({
  title,
  root,
  raw,
  sql,
}: {
  title: string;
  root: ComparedNode | null;
  raw?: string | null;
  sql?: string | null;
}) {
  return (
    <section aria-label={`Plan ${title.toLowerCase()}`} className={styles.planSide}>
      <h4>{title}</h4>
      {sql ? <CodeLine code={sql} copyLabel={`Copy the query ${title.toLowerCase()}`} /> : null}
      {root ? (
        <ul className={styles.planTree} aria-label={`Plan tree ${title.toLowerCase()}`}>
          <Node c={root} />
        </ul>
      ) : raw ? null : (
        <p className={styles.planMissing}>Not recorded</p>
      )}
      {raw ? (
        root ? (
          <details className={styles.planRaw}>
            <summary>Show JSON</summary>
            <CodeBlock label={`Plan ${title.toLowerCase()}`} code={raw} />
          </details>
        ) : (
          <CodeBlock label={`Plan ${title.toLowerCase()}`} code={raw} />
        )
      ) : null}
    </section>
  );
}

function summary(changed: number, onlyBefore: number, onlyAfter: number): string {
  if (changed + onlyBefore + onlyAfter === 0) return 'Same plan shape before and after';
  const parts: string[] = [];
  if (changed) parts.push(`${changed} changed`);
  if (onlyBefore) parts.push(`${onlyBefore} only before`);
  if (onlyAfter) parts.push(`${onlyAfter} only after`);
  return `Nodes: ${parts.join(', ')}`;
}

/** Plans before and after the change as trees, nodes matched by position and marked when they differ (ADR 0043). */
export function PlanComparison({ pairs }: { pairs: PlanPair[] }) {
  if (!pairs.length) return <p className={styles.planMissing}>Not recorded</p>;
  const analyzed = pairs.some((p) => hasActualTime(parsePlan(p.before)) || hasActualTime(parsePlan(p.after)));
  return (
    <div className={styles.planPairs}>
      <p className={styles.planNote}>
        {analyzed
          ? 'Plans of one EXPLAIN (ANALYZE, BUFFERS) execution of the first parameter set after the measured runs. Timing every node adds overhead, so actual times here are not the measured times; the verdict rests on the measured runs.'
          : 'Planner estimates for the first parameter set (EXPLAIN without ANALYZE, so no actual time). The verdict rests on the measured runs, not on the plans.'}
      </p>
      {pairs.map((p) => {
        const before = parsePlan(p.before);
        const after = parsePlan(p.after);
        const c = comparePlans(before, after);
        const parsed = before !== null || after !== null;
        const sameSql = p.sqlBefore === p.sqlAfter;
        return (
          <section key={p.label} aria-label={`Plans of ${p.label}`} className={styles.planPair}>
            <div className={styles.planPairHead}>
              <h3>{p.label}</h3>
              {parsed ? (
                <span className={styles.planNodeMeta}>{summary(c.changed, c.onlyBefore, c.onlyAfter)}</span>
              ) : null}
            </div>
            {sameSql && p.sqlBefore ? (
              <CodeLine code={p.sqlBefore} copyLabel={`Copy the query of ${p.label}`} />
            ) : null}
            <div className={styles.plans}>
              <Side title="Before" root={c.before} raw={p.before} sql={sameSql ? null : p.sqlBefore} />
              <Side title="After" root={c.after} raw={p.after} sql={sameSql ? null : p.sqlAfter} />
            </div>
          </section>
        );
      })}
    </div>
  );
}
