import { useMemo } from 'react';
import { useFixPlan } from '@/entities/fix-plan';
import { useProjectId } from '@/entities/project';
import { E } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { ButtonLink, EmptyState, InlineError, PageHeader, SkeletonRows } from '@/shared/ui';
import { EndpointCard } from './EndpointCard';
import { FixRow } from './FixRow';
import { count, fixCount, planSteps } from './model';
import { NextSteps } from './NextSteps';
import { Steps } from './Steps';
import styles from './FixPlanPage.module.css';

/**
 * SCR-19 Fix plan (ADR 0091): the fixes chosen for the next change of the code, the one thing to do next, and what the
 * requests of the application show after it.
 */
export function FixPlanPage() {
  const projectId = useProjectId();
  const plan = useFixPlan(projectId);
  const skeleton = useDelayedFlag(plan.isPending);
  const fixes = useMemo(() => plan.data?.fixes ?? [], [plan.data]);
  const steps = useMemo(() => planSteps(fixes), [fixes]);
  const problems = new Set(fixes.flatMap((f) => f.suggestion?.problemIds ?? [f.problemId])).size;

  return (
    <>
      <PageHeader
        title="Fix plan"
        subtitle={
          fixes.length ? `${fixCount(fixes.length)} for ${count(problems, 'problem', 'problems')}` : undefined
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
          <Steps current={steps.current} />
          <NextSteps
            projectId={projectId}
            steps={steps}
            instructions={plan.data.instructions ?? null}
            repository={plan.data.repository ?? null}
            pullRequest={plan.data.pullRequest ?? null}
          />
          <div className={styles.columns}>
            <ul className={styles.fixes} aria-label="Fixes">
              {fixes.map((fix) => (
                <FixRow key={fix.id} projectId={projectId} fix={fix} />
              ))}
            </ul>
            <EndpointCard fixes={fixes} />
          </div>
        </>
      )}
    </>
  );
}
