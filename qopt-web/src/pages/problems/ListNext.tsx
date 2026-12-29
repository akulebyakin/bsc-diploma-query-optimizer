import { useSuggestions } from '@/entities/suggestion';
import type { ProblemSummary } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { formatShare } from '@/shared/lib/format';
import { ButtonLink, Chip, NextStep } from '@/shared/ui';

/** Where to start in this list, with the one bright button of the page (ADR 0107). */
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
      <NextStep label="Next" title="Continue in the Fix plan">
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
      fact={
        ready ? (
          <Chip tone="success" icon="circle-check" label={`Fix: ${ready.speedup?.toFixed(1)}× faster`} />
        ) : p.shareOfTime == null ? undefined : (
          `${formatShare(p.shareOfTime)} of the SQL time`
        )
      }
    >
      <ButtonLink variant="primary" to={hrefFor(p.id)}>
        Choose a fix
      </ButtonLink>
    </NextStep>
  );
}
