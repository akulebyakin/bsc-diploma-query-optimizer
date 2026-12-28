import { useAddPlannedFix, useFixPlan } from '@/entities/fix-plan';
import { can, useCurrentUser } from '@/entities/session';
import { paths } from '@/shared/config/routes';
import { Button, ButtonLink } from '@/shared/ui';

/** "Add to plan" of a suggestion, or of a problem that has only advice; once it is in, a link to the plan (ADR 0091). */
export function AddToPlanButton({
  projectId,
  suggestionId,
  problemId,
  title,
  className,
  variant = 'primary',
  before,
}: {
  projectId: number;
  /** Left out for the advice of the problem. */
  suggestionId?: number;
  problemId: number;
  title: string;
  className?: string;
  /** Quiet beside a brighter next step. */
  variant?: 'primary' | 'ghost';
  /** Runs first: takes back "Won't fix". */
  before?: () => Promise<unknown>;
}) {
  const user = useCurrentUser();
  const plan = useFixPlan(projectId);
  const add = useAddPlannedFix(projectId);
  if (!plan.data) return null;
  const planned = plan.data.fixes.some((f) =>
    suggestionId === undefined
      ? !f.suggestion && f.problemId === problemId
      : f.suggestion?.id === suggestionId,
  );
  if (planned && !before)
    return (
      <ButtonLink
        className={className}
        to={paths.fixPlan(projectId)}
        icon="check"
        aria-label={`In plan: ${title}`}
      >
        In plan
      </ButtonLink>
    );
  if (!can(user, 'verify')) return null;
  return (
    <Button
      className={className}
      variant={variant}
      icon="list-checks"
      loading={add.isPending}
      onClick={() =>
        void Promise.resolve(before?.()).then(() =>
          add.mutate(suggestionId === undefined ? { problemId } : { suggestionId }),
        )
      }
      aria-label={`Add to plan: ${title}`}
    >
      Add to plan
    </Button>
  );
}
