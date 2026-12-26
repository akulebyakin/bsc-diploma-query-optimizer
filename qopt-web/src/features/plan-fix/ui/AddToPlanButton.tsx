import { useAddPlannedFix, useFixPlan } from '@/entities/fix-plan';
import { can, useCurrentUser } from '@/entities/session';
import { paths } from '@/shared/config/routes';
import { Button, ButtonLink } from '@/shared/ui';

/** "Add to plan" of one fix; once it is in, a link to the plan (ADR 0091). */
export function AddToPlanButton({
  projectId,
  suggestionId,
  title,
  className,
}: {
  projectId: number;
  suggestionId: number;
  title: string;
  className?: string;
}) {
  const user = useCurrentUser();
  const plan = useFixPlan(projectId);
  const add = useAddPlannedFix(projectId);
  if (!plan.data) return null;
  if (plan.data.fixes.some((f) => f.suggestion.id === suggestionId))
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
      variant="primary"
      icon="list-checks"
      loading={add.isPending}
      onClick={() => add.mutate(suggestionId)}
      aria-label={`Add to plan: ${title}`}
    >
      Add to plan
    </Button>
  );
}
