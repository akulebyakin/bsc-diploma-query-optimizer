import { useCallback } from 'react';
import { useSuggestions } from '@/entities/suggestion';
import type { ProblemSummary } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { formatShare } from '@/shared/lib/format';
import { ButtonLink, Chip, NextStep } from '@/shared/ui';

/** PROTOTYPE: "Tested, 4.6× faster", "2 fixes" or how the problem goes away, for the list. */
export function useFixCell(projectId: number) {
  const suggestions = useSuggestions(projectId).data;
  return useCallback(
    (p: ProblemSummary) => {
      if (p.type === 'CHATTY_REQUEST') return 'With the problems below';
      const own = (suggestions ?? []).filter((s) => s.problemIds.includes(p.id));
      const best = own
        .filter((s) => s.verdict === 'IMPROVES')
        .sort((a, b) => (b.speedup ?? 0) - (a.speedup ?? 0))[0];
      if (best)
        return (
          <Chip tone="success" icon="circle-check" label={`Tested, ${best.speedup?.toFixed(1)}× faster`} />
        );
      if (own.some((s) => s.verdict)) return 'Tested, no clear gain';
      return own.length ? `${own.length} to test` : 'Advice only';
    },
    [suggestions],
  );
}

/** PROTOTYPE: where to start in this list. One bright button, in place of the three tiles. */
export function ListNext({
  projectId,
  items,
  planned,
  hrefFor,
}: {
  projectId: number;
  items: ProblemSummary[];
  planned: boolean;
  hrefFor: (id: number) => string;
}) {
  const suggestions = useSuggestions(projectId).data ?? [];
  if (!items.length) return null;
  if (planned)
    return (
      <NextStep
        turn="you"
        title="Change the code"
        note="The fixes are chosen. The plan shows what to do with them."
      >
        <ButtonLink variant="primary" to={paths.fixPlan(projectId)}>
          Open Fix plan
        </ButtonLink>
      </NextStep>
    );
  const ready = suggestions.find(
    (s) => s.verdict === 'IMPROVES' && s.problemIds.some((id) => items.some((p) => p.id === id)),
  );
  const untested = (id: number) => suggestions.some((s) => !s.verdict && s.problemIds.includes(id));
  const p =
    items.find((x) => ready?.problemIds.includes(x.id)) ?? items.find((x) => untested(x.id)) ?? items[0];
  if (!p) return null;
  return (
    <NextStep
      label="Start here"
      title={p.title}
      note={
        <>
          <code>{p.endpoint}</code>
          {p.shareOfTime == null ? null : `, ${formatShare(p.shareOfTime)} of the database time`}
          {ready
            ? `. A tested fix makes it ${ready.speedup?.toFixed(1)}× faster.`
            : untested(p.id)
              ? '. Its fix is not tested yet.'
              : '.'}
        </>
      }
    >
      <ButtonLink variant="primary" to={hrefFor(p.id)}>
        Choose a fix
      </ButtonLink>
    </NextStep>
  );
}
