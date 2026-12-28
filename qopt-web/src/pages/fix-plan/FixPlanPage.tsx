import { useMemo } from 'react';
import { FixPath, useFixPlan } from '@/entities/fix-plan';
import { useProjectId } from '@/entities/project';
import { E } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { Banner, ButtonLink, EmptyState, InlineError, PageHeader, SkeletonRows } from '@/shared/ui';
import { EndpointCard } from './EndpointCard';
import { count, fixCount, planSteps } from './model';
import { PlanCards } from './PlanCards';
import styles from './FixPlanPage.module.css';

/**
 * SCR-19 Fix plan (ADR 0091): the fixes chosen for the next change of the code, the one thing to do next, and what the
 * requests of the application show after it.
 */
export function FixPlanPage() {
  const projectId = useProjectId();
  const plan = useFixPlan(projectId);
  const skeleton = useDelayedFlag(plan.isPending);
  const all = useMemo(() => plan.data?.fixes ?? [], [plan.data]);
  // Prototype: a fix that works live leaves the plan; its problem is in the Fixed tab of Problems.
  const fixes = useMemo(() => all.filter((f) => f.step !== 'DONE'), [all]);
  const works = all.length - fixes.length;
  const steps = useMemo(() => planSteps(fixes), [fixes]);
  const testing = fixes.length - steps.change.length - steps.check.length;
  const problems = new Set(fixes.flatMap((f) => f.suggestion?.problemIds ?? [f.problemId])).size;

  return (
    <>
      <PageHeader
        title="Fix plan"
        subtitle={
          fixes.length ? `${fixCount(fixes.length)} for ${count(problems, 'problem', 'problems')}` : undefined
        }
        actions={<ButtonLink to={paths.verifications(projectId)}>All tests</ButtonLink>}
        info="The fixes for your next change of the code. The project's team shares one plan."
      />
      {works ? (
        <div className={styles.works}>
          <Banner
            tone="success"
            action={
              <ButtonLink to={`${paths.problems(projectId)}?status=NOT_DETECTED`}>Open Fixed</ButtonLink>
            }
          >
            <b>{`${fixCount(works)} ${works === 1 ? 'works' : 'work'} live.`}</b>{' '}
            {`Moved to Fixed on the Problems page.`}
          </Banner>
        </div>
      ) : null}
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
                testing ? '#test' : undefined,
                steps.change.length ? '#change' : undefined,
                steps.check.length ? '#live' : undefined,
              ]}
              counts={[undefined, testing, steps.change.length, steps.check.length]}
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
