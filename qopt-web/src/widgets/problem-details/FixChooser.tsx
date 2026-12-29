import { useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import {
  Advice,
  FixChange,
  noTestReason,
  plannedFor,
  shortTitle,
  testable,
  useFixPlan,
  useRemovePlannedFix,
} from '@/entities/fix-plan';
import { useClearWontFix } from '@/entities/problem';
import { useProject } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { TestProgress } from '@/entities/verification';
import { usePlanFix, useTestFix } from '@/features/plan-fix';
import { errorText, WontFixButton } from '@/features/wont-fix';
import type { ProblemDetail, Suggestion } from '@/shared/api';
import { I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';
import { formatDate } from '@/shared/lib/format';
import { Button, ButtonLink, Icon, InfoTip, toast, type IconName } from '@/shared/ui';
import { factText } from './model';
import styles from './FixChooser.module.css';

/** The one way from a problem to its fix (ADR 0107): a problem has fixes, a fix has a test, the plan holds fixes. */
export function FixChooser({
  problem: p,
  projectId,
  level,
}: {
  problem: ProblemDetail;
  projectId: number;
  level: 2 | 3;
}) {
  const plan = useFixPlan(projectId);
  const add = usePlanFix(projectId);
  const user = useCurrentUser();
  const mayPlan = can(user, 'verify');
  const remove = useRemovePlannedFix(projectId);
  const clear = useClearWontFix(p.id);
  const noCopy = useProject(projectId).data?.hasSnapshot === false;
  const best = p.suggestions.find((s) => s.verdict === 'IMPROVES') ?? p.suggestions[0];
  const planned = plannedFor(plan.data?.fixes, p.id);
  const [picked, setPicked] = useState<number | null>(null);
  const chosen = picked ?? planned?.suggestion?.id ?? best?.id ?? null;
  const Heading = level === 2 ? 'h2' : 'h3';
  const rejected = p.status === 'WONT_FIX';
  const locked = rejected || Boolean(planned);
  const many = p.suggestions.length > 1;
  const shown = locked && planned ? p.suggestions.filter((s) => s.id === chosen) : p.suggestions;
  const noGain = Boolean(p.suggestions.find((s) => s.id === chosen && s.verdict && s.verdict !== 'IMPROVES'));
  const current = p.suggestions.find((s) => s.id === chosen);

  return (
    <section className={styles.block}>
      <Heading>
        {planned ? 'Chosen fix' : many ? 'Choose a fix' : 'Fix'}
        <InfoTip>
          Test a fix on a copy of your database before you change the code. If a copy cannot show its effect,
          you check it in the running application after the change.
        </InfoTip>
      </Heading>
      <div className={styles.fixes} role={many && !locked ? 'radiogroup' : undefined} aria-label="Fixes">
        {shown.length === 0 ? (
          <Row title={shortTitle(p.fixTitle)} test={<LiveLater />}>
            <Advice
              text={
                factText(p, 'advice') ??
                (p.noSuggestionReason
                  ? I.I05(p.noSuggestionReason)
                  : 'Work it out from the query and its place in the code.')
              }
            />
          </Row>
        ) : (
          shown.map((s) => (
            <Row
              key={s.id}
              title={shortTitle(s.title)}
              pick={many && !locked ? { on: s.id === chosen, set: () => setPicked(s.id) } : undefined}
              test={<TestOf fix={s} projectId={projectId} noCopy={noCopy} quiet={rejected} />}
            >
              <FixChange title={shortTitle(s.title)} change={s.change} kind={s.kind} />
            </Row>
          ))
        )}
      </div>
      {rejected && p.wontFix ? (
        <div className={cx(styles.state, styles.no)}>
          <span>
            <b>Rejected.</b> {p.wontFix.reason}{' '}
            <InfoTip>{`${p.wontFix.markedBy}, ${formatDate(p.wontFix.markedAt)}`}</InfoTip>
          </span>
          {can(user, 'decide') ? (
            <Button
              loading={clear.isPending}
              onClick={() => clear.mutate(undefined, { onError: (e) => toast.error(errorText(e)) })}
            >
              Back to To do
            </Button>
          ) : null}
        </div>
      ) : planned ? (
        <div className={cx(styles.state, styles.yes)}>
          <span>
            <Icon name="check" />
            <b>In the plan</b>
          </span>
          <span className={styles.pair}>
            <ButtonLink to={paths.fixPlan(projectId)} variant="primary">
              Open Fix plan
            </ButtonLink>
            {mayPlan && planned.step !== 'CHECK_LIVE' ? (
              <Button variant="ghost" loading={remove.isPending} onClick={() => remove.mutate(planned.id)}>
                Take out
              </Button>
            ) : null}
          </span>
        </div>
      ) : (
        <Decision
          note={
            noGain
              ? 'The test showed no gain. The team can still choose this fix.'
              : mayPlan && !noCopy && current && testable(current)
                ? 'The test starts when you add it to the plan.'
                : undefined
          }
        >
          {mayPlan ? (
            <Button
              variant="success"
              icon="list-checks"
              loading={add.isPending}
              disabled={!plan.data}
              onClick={() => add.mutate({ problemId: p.id, suggestion: current })}
            >
              Add to plan
            </Button>
          ) : null}
          <WontFixButton key={p.id} problem={p} projectId={projectId} />
        </Decision>
      )}
    </section>
  );
}

function Decision({ children, note }: { children: ReactNode; note?: string }) {
  return (
    <div className={styles.decision}>
      <div className={styles.pair}>{children}</div>
      {note ? <InfoTip>{note}</InfoTip> : null}
    </div>
  );
}

function Row({
  title,
  pick,
  test,
  children,
}: {
  title: string;
  pick?: { on: boolean; set: () => void };
  test: ReactNode;
  children: ReactNode;
}) {
  return (
    <div className={cx(styles.fix, pick?.on && styles.on)}>
      <label className={styles.title}>
        {pick ? <input type="radio" name="fix" checked={pick.on} onChange={pick.set} /> : null}
        {title}
      </label>
      {children}
      {test}
    </div>
  );
}

function Test({
  icon,
  text,
  tone,
  children,
}: {
  icon: IconName;
  text: ReactNode;
  tone?: 'good' | 'bad';
  children?: ReactNode;
}) {
  return (
    <div className={styles.test}>
      <span className={cx(styles.result, tone && styles[tone])}>
        <Icon name={icon} />
        {text}
      </span>
      {children}
    </div>
  );
}

/** No copy can show the effect: the check is still to come, in the running application. */
function LiveLater({ changesData = false }: { changesData?: boolean }) {
  return (
    <Test icon="monitor" text="Can't be tested on a copy. After the change, check it in the running app.">
      <InfoTip label="Why?">{noTestReason(changesData)}</InfoTip>
    </Test>
  );
}

/** Always one line in the same place, whatever the type of the problem. */
function TestOf({
  fix: s,
  projectId,
  noCopy,
  quiet,
}: {
  fix: Suggestion;
  projectId: number;
  noCopy: boolean;
  quiet: boolean;
}) {
  const test = useTestFix();
  const mayTest = can(useCurrentUser(), 'verify');
  // A started test is read back with the problem; until then its own answer has the id.
  const started = test.data && s.lastVerificationId !== test.data.id ? test.data.id : null;
  const running = s.runningVerificationId ?? started;
  if (running) return <TestProgress id={running} />;
  if (s.verdict && s.lastVerificationId) {
    const good = s.verdict === 'IMPROVES';
    return (
      <Test
        icon={good ? 'circle-check' : 'circle-minus'}
        tone={good ? 'good' : undefined}
        text={
          <>
            Test result:{' '}
            <b>
              {good
                ? `${s.speedup?.toFixed(1)}× faster`
                : s.verdict === 'DEGRADES'
                  ? 'Slower'
                  : 'No clear gain'}
            </b>
          </>
        }
      >
        <Link to={paths.verification(projectId, s.lastVerificationId)}>Details</Link>
        {s.verdict === 'INCONCLUSIVE' && mayTest && !quiet ? (
          <Link to={paths.verify(projectId, s.id)}>Test again</Link>
        ) : null}
      </Test>
    );
  }
  if (s.changesData) return <LiveLater changesData />;
  if (noCopy)
    return (
      <Test icon="circle" text="Needs a database copy">
        <Link to={paths.snapshots(projectId)}>Add</Link>
      </Test>
    );
  // The newest test has no verdict: it failed, was not started or was cancelled.
  const failed = s.lastVerificationId;
  return (
    <Test icon={failed ? 'circle-x' : 'circle'} text={failed ? 'Not finished' : 'Not tested yet'}>
      {failed ? <Link to={paths.verification(projectId, failed)}>Why</Link> : null}
      {quiet || !mayTest ? null : (
        <button
          type="button"
          className={styles.linkButton}
          disabled={test.isPending}
          onClick={() => test.mutate(s.id)}
        >
          {failed ? 'Try again' : 'Test now'}
        </button>
      )}
    </Test>
  );
}
