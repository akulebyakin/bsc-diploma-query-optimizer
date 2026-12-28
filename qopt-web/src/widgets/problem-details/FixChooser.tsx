import { useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import { TestProgress, useAddPlannedFix, useFixPlan, useRemovePlannedFix } from '@/entities/fix-plan';
import { useClearWontFix } from '@/entities/problem';
import { useProject } from '@/entities/project';
import { WontFixButton } from '@/features/wont-fix';
import type { PlannedFix, ProblemDetail, Suggestion } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';
import { formatDate, formatMs } from '@/shared/lib/format';
import { Button, ButtonLink, CodeLine, Icon, InfoTip, type IconName } from '@/shared/ui';
import { factText } from './model';
import styles from './FixChooser.module.css';

/** PROTOTYPE of the one way from a problem to its fix: a problem has fixes, a fix has a test, the plan holds fixes. */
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
  const add = useAddPlannedFix(projectId);
  const remove = useRemovePlannedFix(projectId);
  const clear = useClearWontFix(p.id);
  const noCopy = useProject(projectId).data?.hasSnapshot === false;
  const best = p.suggestions.find((s) => s.verdict === 'IMPROVES') ?? p.suggestions[0];
  const planned = plan.data?.fixes.find((f) =>
    f.suggestion ? p.suggestions.some((s) => s.id === f.suggestion?.id) : f.problemId === p.id,
  );
  const [picked, setPicked] = useState<number | null>(null);
  const [changing, setChanging] = useState(false);
  const chosen = picked ?? planned?.suggestion?.id ?? best?.id ?? null;
  const Heading = level === 2 ? 'h2' : 'h3';
  const rejected = p.status === 'WONT_FIX';
  const locked = rejected || (Boolean(planned) && !changing);
  const many = p.suggestions.length > 1;
  const parts = p.topQueries.flatMap((q) => (q.problem ? [{ ...q.problem, n: q.perRequest }] : []));
  const shown = locked && planned ? p.suggestions.filter((s) => s.id === chosen) : p.suggestions;
  const noGain = Boolean(p.suggestions.find((s) => s.id === chosen && s.verdict && s.verdict !== 'IMPROVES'));
  const current = p.suggestions.find((s) => s.id === chosen);

  if (parts.length > 0 && p.suggestions.length === 0)
    return (
      <section className={styles.block}>
        <Heading>Fixed through these problems</Heading>
        <ul className={styles.parts}>
          {parts.map((x) => {
            const inPlan = plan.data?.fixes.find((f) => f.problemId === x.id);
            return (
              <li key={x.id}>
                <Link to={paths.problem(projectId, x.id)}>{x.title}</Link>
                <span className={styles.muted}>{x.n} of {p.measure?.value} queries</span>
                <span className={cx(styles.where, inPlan && styles.good)}>{inPlan ? stepName(inPlan) : 'To do'}</span>
              </li>
            );
          })}
        </ul>
        <Decision>
          <ButtonLink to={paths.problem(projectId, parts[0]?.id ?? p.id)} variant="primary">
            Open the first one
          </ButtonLink>
          <WontFixButton key={p.id} problem={p} projectId={projectId} />
        </Decision>
      </section>
    );

  return (
    <section className={styles.block}>
      <Heading>
        {planned && !changing ? 'Chosen fix' : many ? 'Choose a fix' : 'Fix'}
        <InfoTip>
          A fix is tested on a copy of your database. If a copy cannot show its effect, it is checked in the
          running application.
        </InfoTip>
      </Heading>
      <div className={styles.fixes} role={many && !locked ? 'radiogroup' : undefined} aria-label="Fixes">
        {shown.length === 0 ? (
          <Row title="Change it by hand" test={<Test icon="monitor" text="Checked live after the change" />}>
            <p className={styles.advice}>{factText(p, 'advice') ?? 'Work it out from the query and its place in the code.'}</p>
          </Row>
        ) : (
          shown.map((s) => (
            <Row
              key={s.id}
              title={s.title}
              pick={many && !locked ? { on: s.id === chosen, set: () => setPicked(s.id) } : undefined}
              test={<TestOf fix={s} projectId={projectId} noCopy={noCopy} quiet={rejected} />}
            >
              <CodeLine code={s.change} copyLabel={`Copy the fix: ${s.title}`} />
            </Row>
          ))
        )}
      </div>
      {rejected && p.wontFix ? (
        <div className={cx(styles.state, styles.no)}>
          <span>
            <b>Rejected.</b> {p.wontFix.reason}{' '}
            <span className={styles.muted}>
              {p.wontFix.markedBy} · {formatDate(p.wontFix.markedAt)}
            </span>
          </span>
          <Button loading={clear.isPending} onClick={() => clear.mutate(undefined)}>
            Back to To do
          </Button>
        </div>
      ) : planned && !changing ? (
        <div className={cx(styles.state, styles.yes)}>
          <span>
            <Icon name="check" />
            <b>In the plan.</b> {stepText(planned)}
          </span>
          <span className={styles.pair}>
            <ButtonLink to={paths.fixPlan(projectId)} variant="primary">
              Open Fix plan
            </ButtonLink>
            <Button variant="ghost" loading={remove.isPending} onClick={() => remove.mutate(planned.id)}>
              Take out
            </Button>
          </span>
        </div>
      ) : (
        <Decision note={
            noGain
              ? 'The test showed no gain, so it cannot go into the plan.'
              : current && !current.verdict && !current.changesData
                ? 'Tested automatically once it is in the plan.'
                : undefined
          }>
          <Button
            variant="primary"
            icon="list-checks"
            loading={add.isPending}
            disabled={noGain}
            onClick={() =>
              add.mutate(chosen === null ? { problemId: p.id } : { suggestionId: chosen }, {
                onSuccess: () => setChanging(false),
              })
            }
          >
            Add to plan
          </Button>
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
      {note ? <span className={styles.muted}>{note}</span> : null}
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

function Test({ icon, text, tone, children }: { icon: IconName; text: ReactNode; tone?: 'good' | 'bad'; children?: ReactNode }) {
  return (
    <div className={styles.test}>
      <span className={styles.label}>Test</span>
      <span className={cx(styles.result, tone && styles[tone])}>
        <Icon name={icon} />
        {text}
      </span>
      {children}
    </div>
  );
}

/** Always one line in the same place, whatever the type of the problem. */
function TestOf({ fix: s, projectId, noCopy, quiet }: { fix: Suggestion; projectId: number; noCopy: boolean; quiet: boolean }) {
  const [started, setStarted] = useState(false);
  if (started || localStorage.getItem('mockup.testing') === String(s.id)) return <TestProgress />;
  if (s.runningVerificationId)
    return (
      <Test icon="loader-circle" text="Running on a copy">
        <Link to={paths.verification(projectId, s.runningVerificationId)}>Details</Link>
      </Test>
    );
  if (s.verdict && s.lastVerificationId) {
    const times =
      s.beforeMedianMs != null && s.afterMedianMs != null
        ? `${formatMs(s.beforeMedianMs)} → ${formatMs(s.afterMedianMs)}`
        : null;
    const good = s.verdict === 'IMPROVES';
    return (
      <Test
        icon={good ? 'circle-check' : 'circle-minus'}
        tone={good ? 'good' : undefined}
        text={
          <>
            <b>{good ? `${s.speedup?.toFixed(1)}× faster` : s.verdict === 'DEGRADES' ? 'Slower' : 'No clear gain'}</b>
            {times ? <span className={styles.muted}>{times}</span> : null}
          </>
        }
      >
        <Link to={paths.verification(projectId, s.lastVerificationId)}>Details</Link>
      </Test>
    );
  }
  if (s.changesData) return <Test icon="monitor" text="Not possible on a copy, checked live after the change" />;
  if (noCopy)
    return (
      <Test icon="circle" text="Needs a database copy">
        <Link to={paths.snapshots(projectId)}>Add</Link>
      </Test>
    );
  return (
    <Test icon="circle" text="Not tested yet">
      {quiet ? null : (
        <button type="button" className={styles.linkButton} onClick={() => setStarted(true)}>
          Test now
        </button>
      )}
    </Test>
  );
}

/** Where the fix stands on the path. */
export function pathStep(fix: PlannedFix | undefined): number {
  if (!fix) return 1;
  switch (fix.step) {
    case 'TEST':
    case 'TESTING':
    case 'ACCEPT':
    case 'NO_EFFECT':
    case 'REJECTED':
      return 2;
    case 'CHECK_LIVE':
      return 4;
    case 'DONE':
      return 5;
    default:
      return 3;
  }
}

const stepName = (f: PlannedFix) => ['', 'To do', 'Testing', 'Change the code', 'Check live', 'Fixed'][pathStep(f)];
const stepText = (f: PlannedFix) =>
  ['', '', 'The test is running.', 'Next: change the code.', 'Next: check it live.', 'It works live.'][pathStep(f)];
