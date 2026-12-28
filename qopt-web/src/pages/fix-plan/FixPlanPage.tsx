import { useEffect, useMemo, useRef } from 'react';
import { FixPath, useFixPlan } from '@/entities/fix-plan';
import { useProjectId } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { E, S } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { useDevice } from '@/shared/lib/device';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { ButtonLink, EmptyState, InlineError, PageHeader, SkeletonRows, toast } from '@/shared/ui';
import { EndpointCard } from './EndpointCard';
import { planSteps } from './model';
import { PlanCards } from './PlanCards';
import styles from './FixPlanPage.module.css';

/**
 * SCR-19 Fix plan (ADR 0091, ADR 0107, ADR 0110): the fixes chosen for the next change of the code, the one thing to do next, and what the
 * requests of the application show after it.
 */
export function FixPlanPage() {
  const projectId = useProjectId();
  const plan = useFixPlan(projectId);
  const skeleton = useDelayedFlag(plan.isPending);
  // A fix that works live has left the plan; it is on the page "Fixed".
  const fixes = useMemo(() => (plan.data?.fixes ?? []).filter((f) => f.step !== 'DONE'), [plan.data]);
  // An administrator's phone has no tab for "Fixed" (ADR 0110).
  const admin = can(useCurrentUser(), 'administer');
  const { navigation } = useDevice();
  const noTab = admin && ['tab-bar', 'icon-row'].includes(navigation);
  const checking = useRef<readonly number[]>([]);
  useEffect(() => {
    if (!plan.data) return;
    // Its row goes away while the user looks at it, so say where it went.
    if (plan.data.fixes.some((f) => f.step === 'DONE' && checking.current.includes(f.id)))
      toast.success(S.S12);
    checking.current = plan.data.fixes.filter((f) => f.step === 'CHECK_LIVE').map((f) => f.id);
  }, [plan.data]);
  const steps = useMemo(() => planSteps(fixes), [fixes]);

  return (
    <>
      <PageHeader
        title="Fix plan"
        actions={
          <>
            {noTab ? <ButtonLink to={paths.fixed(projectId)}>Fixed</ButtonLink> : null}
            <ButtonLink to={paths.report(projectId)}>Report</ButtonLink>
          </>
        }
        info="The fixes for your next change of the code. The project's team shares one plan."
      />
      {plan.isError && !plan.data ? (
        <InlineError noun="plan" onRetry={() => void plan.refetch()} retrying={plan.isFetching} />
      ) : plan.isPending ? (
        skeleton ? (
          <SkeletonRows label="Loading plan" />
        ) : null
      ) : fixes.length === 0 ? (
        <EmptyState
          message={E.E10}
          action={
            <ButtonLink to={paths.problems(projectId)} variant="primary">
              Open problems
            </ButtonLink>
          }
        />
      ) : (
        <>
          <div className={styles.path}>
            <FixPath
              now={0}
              to={[
                paths.problems(projectId),
                undefined,
                steps.change.length ? '#change' : undefined,
                steps.check.length ? '#live' : undefined,
              ]}
              counts={[undefined, undefined, steps.change.length, steps.check.length]}
            />
          </div>
          <div className={styles.columns}>
            <PlanCards projectId={projectId} plan={plan.data} steps={steps} />
            <EndpointCard fixes={fixes} />
          </div>
        </>
      )}
    </>
  );
}
