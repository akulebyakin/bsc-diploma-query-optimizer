import { useClearWontFix } from '@/entities/problem';
import { can, useCurrentUser } from '@/entities/session';
import { AddToPlanButton } from '@/features/plan-fix';
import { WontFixButton } from '@/features/wont-fix';
import type { ProblemDetail } from '@/shared/api';
import { Icon } from '@/shared/ui';
import styles from './ProblemDetails.module.css';

/** What the team does with the problem: "Add to plan" or "Won't fix", never both; the other half switches. */
export function FixChoice({
  problem: p,
  projectId,
  suggestionId,
  title,
  bright = false,
}: {
  problem: ProblemDetail;
  projectId: number;
  suggestionId?: number;
  title: string;
  /** "Add to plan" is the next step itself: nothing can be tested. */
  bright?: boolean;
}) {
  const user = useCurrentUser();
  const clear = useClearWontFix(p.id);
  const wontFix = p.status === 'WONT_FIX';
  const mayDecide = can(user, 'decide');
  if (wontFix && !mayDecide) return null;
  return (
    <div className={styles.choice} role="group" aria-label="Fix it or leave it">
      <AddToPlanButton
        projectId={projectId}
        suggestionId={suggestionId}
        problemId={p.id}
        title={title}
        className={styles.choiceItem}
        variant={bright && !wontFix ? 'primary' : 'ghost'}
        before={wontFix ? () => clear.mutateAsync(undefined) : undefined}
      />
      {wontFix ? (
        <span className={styles.choicePicked}>
          <Icon name="check" />
          Won&apos;t fix
        </span>
      ) : (
        <WontFixButton key={p.id} problem={p} projectId={projectId} className={styles.choiceItem} />
      )}
    </div>
  );
}
