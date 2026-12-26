import { useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import { useMarkCodeChanged } from '@/entities/fix-plan';
import { useProject } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { useAcceptFixes, useTestFixes, type FixFailure } from '@/features/plan-fix';
import { ERR, I, S } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { copyText } from '@/shared/lib/clipboard';
import { Banner, Button, CodeBlock, Icon, InfoTip, SegmentedControl, toast } from '@/shared/ui';
import { fixCount, round, type PlanSteps } from './model';
import styles from './FixPlanPage.module.css';

interface StepProps {
  title: string;
  info?: string;
  action?: ReactNode;
  children?: ReactNode;
}

function Step({ title, info, action, children }: StepProps) {
  return (
    <section className={styles.next} aria-label={title}>
      <div className={styles.nextHead}>
        <h2>
          {title}
          {info ? <InfoTip>{info}</InfoTip> : null}
        </h2>
        {action}
      </div>
      {children}
    </section>
  );
}

async function copy(text: string) {
  if (await copyText(text)) toast.success(S.S02);
  else toast.error(ERR.ERR04);
}

/**
 * What to do now. Usually one card; fixes that stand at different steps each get theirs, so one fix that cannot be
 * tested does not hold up the others.
 */
export function NextSteps({
  projectId,
  steps,
  instructions,
}: {
  projectId: number;
  steps: PlanSteps;
  instructions: string | null;
}) {
  const { test, testing, accept, change, check, done } = steps;
  const [failures, setFailures] = useState<FixFailure[]>([]);
  const user = useCurrentUser();
  const mayChange = can(user, 'verify');
  return (
    <>
      {failures.length ? (
        <Banner tone="error">
          <ul className={styles.failures}>
            {failures.map((f) => (
              <li key={f.title}>
                <b>{f.title}:</b> {f.reason}
              </li>
            ))}
          </ul>
        </Banner>
      ) : null}
      {testing.length ? (
        <Step
          title={`Testing ${fixCount(testing.length)}`}
          info="One after another. You can close this page."
        />
      ) : null}
      {test.length ? (
        <TestStep projectId={projectId} steps={steps} mayChange={mayChange} onDone={setFailures} />
      ) : null}
      {accept.length ? <AcceptStep steps={steps} onDone={setFailures} /> : null}
      {change.length ? (
        <CodeStep
          projectId={projectId}
          steps={steps}
          instructions={instructions}
          mayChange={mayChange}
          key={change.map((f) => f.suggestion.id).join()}
        />
      ) : null}
      {check.length ? <LiveStep steps={steps} /> : null}
      {steps.current === 5 ? (
        <Step
          title={
            done.length
              ? `${fixCount(done.length)} ${done.length === 1 ? 'is' : 'are'} in the code`
              : 'Nothing to put into the code'
          }
          info={
            done.length
              ? 'Other traffic can change the numbers too.'
              : 'The tests showed no improvement, or the fixes were rejected.'
          }
        />
      ) : null}
    </>
  );
}

function TestStep({
  projectId,
  steps: { test, testing },
  mayChange,
  onDone,
}: {
  projectId: number;
  steps: PlanSteps;
  mayChange: boolean;
  onDone: (failures: FixFailure[]) => void;
}) {
  const start = useTestFixes();
  const user = useCurrentUser();
  const noCopy = useProject(projectId).data?.hasSnapshot === false;
  const blocked = !mayChange ? I.I18 : noCopy ? I.I19 : null;
  return (
    <Step
      title={testing.length ? 'Not tested yet' : 'Test every fix'}
      info="Each fix is tested alone on a copy of the database. Your code stays as it is."
      action={
        <Button
          variant="primary"
          loading={start.isPending}
          disabled={blocked !== null}
          aria-describedby={blocked ? 'why-test' : undefined}
          onClick={() => start.mutate(test, { onSuccess: onDone })}
        >
          {`Test ${fixCount(test.length)}`}
        </Button>
      }
    >
      {blocked ? (
        <p id="why-test" className={styles.note}>
          {blocked}{' '}
          {noCopy && can(user, 'addSnapshot') ? (
            <Link to={paths.snapshots(projectId)}>Add database copy</Link>
          ) : null}
        </p>
      ) : null}
    </Step>
  );
}

function AcceptStep({
  steps: { accept },
  onDone,
}: {
  steps: PlanSteps;
  onDone: (failures: FixFailure[]) => void;
}) {
  const decide = useAcceptFixes();
  const user = useCurrentUser();
  if (!can(user, 'decide'))
    return (
      <Step
        title="Waiting for a tech lead"
        info="Only a tech lead accepts a fix."
        action={
          <Button icon="copy" onClick={() => void copy(window.location.href)}>
            Copy link
          </Button>
        }
      />
    );
  return (
    <Step
      title={`${fixCount(accept.length)} ${accept.length === 1 ? 'helps' : 'help'}`}
      info="To reject one, open it."
      action={
        <Button
          variant="primary"
          loading={decide.isPending}
          onClick={() => decide.mutate(accept, { onSuccess: onDone })}
        >
          {`Accept ${fixCount(accept.length)}`}
        </Button>
      }
    />
  );
}

function CodeStep({
  projectId,
  steps: { change },
  instructions,
  mayChange,
}: {
  projectId: number;
  steps: PlanSteps;
  instructions: string | null;
  mayChange: boolean;
}) {
  const [how, setHow] = useState<'agent' | 'hand'>('agent');
  const changed = useMarkCodeChanged(projectId);
  return (
    <Step
      title="Change the code"
      info="Claude Code can also read this plan itself and mark it as done: connect it once in your profile."
      action={
        mayChange ? (
          <Button
            variant="primary"
            loading={changed.isPending}
            onClick={() => changed.mutate(change.map((f) => f.suggestion.id))}
          >
            Code is changed
          </Button>
        ) : null
      }
    >
      <SegmentedControl
        legend="Who changes the code"
        hideLegend
        name="fix-plan-how"
        value={how}
        options={[
          { value: 'agent', label: 'Claude Code' },
          { value: 'hand', label: 'By hand' },
        ]}
        onChange={setHow}
      />
      {how === 'agent' && instructions ? (
        <div className={styles.agent}>
          {/* Focusable so keyboard users can scroll it (axe scrollable-region-focusable). */}
          {/* eslint-disable-next-line jsx-a11y/no-noninteractive-tabindex -- see the line above */}
          <pre tabIndex={0} aria-label="Text for Claude Code">
            {instructions}
          </pre>
          <Button icon="copy" onClick={() => void copy(instructions)}>
            Copy for Claude Code
          </Button>
        </div>
      ) : (
        change.map((f) => (
          <CodeBlock key={f.suggestion.id} code={f.change} label={f.placeInCode ?? f.suggestion.title} />
        ))
      )}
    </Step>
  );
}

function LiveStep({ steps: { check } }: { steps: PlanSteps }) {
  const same = check.filter((f) => f.live === 'NO_CHANGE');
  const endpoints = [...new Set(check.flatMap((f) => (f.endpoint ? [f.endpoint] : [])))];
  const requests = Math.max(0, ...check.map((f) => f.after?.requests ?? 0));
  return (
    <Step
      title={same.length === check.length ? 'No effect yet' : 'Waiting for new requests'}
      info="The next requests of your application are compared with those before the change."
    >
      <p className={styles.live}>
        <Icon name="loader-circle" />
        <span>
          {'Restart the application and open '}
          {endpoints.map((e, i) => (
            <span key={e}>
              {i ? ', ' : null}
              <code>{e}</code>
            </span>
          ))}
          {requests ? `. ${round(requests)} new ${requests === 1 ? 'request' : 'requests'} so far` : null}.
        </span>
      </p>
    </Step>
  );
}
