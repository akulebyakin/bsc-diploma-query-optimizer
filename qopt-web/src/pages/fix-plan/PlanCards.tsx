import { useState, type ReactNode } from 'react';
import { useCreatePullRequest, useMarkCodeChanged } from '@/entities/fix-plan';
import { useAcceptFixes, useTestFixes } from '@/features/plan-fix';
import type { FixPlan, PlannedFix } from '@/shared/api';
import { S } from '@/shared/config/messages';
import { copyText } from '@/shared/lib/clipboard';
import {
  Banner,
  Button,
  ButtonLink,
  CodeLine,
  ConfirmDialog,
  Icon,
  InfoTip,
  SegmentedControl,
  toast,
} from '@/shared/ui';
import { FixRow } from './FixRow';
import { fixCount, type PlanSteps } from './model';
import styles from './FixPlanPage.module.css';

/** PROTOTYPE of the choice of fixes; not wired to every state of the page. */
export function PlanCards({
  projectId,
  plan,
  steps,
}: {
  projectId: number;
  plan: FixPlan;
  steps: PlanSteps;
}) {
  const pr = plan.pullRequest;
  const busy = pr?.status === 'RUNNING' || pr?.status === 'OPEN';
  const inPr = busy ? steps.change.filter((f) => pr.fixIds.includes(f.id)) : [];
  const ready = steps.change.filter((f) => !inPr.includes(f));
  const [removed, setRemoved] = useState<PlannedFix | null>(null);
  const test = useTestFixes();
  const accept = useAcceptFixes();
  // One bright button: the step closest to the code.
  const lead = busy ? 'pr' : ready.length ? 'code' : steps.accept.length ? 'accept' : 'test';
  const tone = (step: string) => (lead === step ? 'primary' : 'secondary');
  return (
    <div className={styles.cards}>
      {removed ? (
        <Banner tone="info" action={<Button onClick={() => setRemoved(null)}>Undo</Button>}>
          <b>{removed.title}</b> is out of the plan. Your code did not change.
        </Banner>
      ) : null}
      {busy ? (
        <Group
          title={`Pull request #${pr.number}`}
          info="Query Optimizer reads its state from GitHub and never merges."
          action={
            <ButtonLink
              to={pr.url ?? ''}
              target="_blank"
              rel="noreferrer"
              icon="external-link"
              variant="primary"
            >
              Open in GitHub
            </ButtonLink>
          }
          projectId={projectId}
          fixes={inPr}
          locked
        >
          <p className={styles.live}>
            <Icon name="circle-check" />
            <span>Checks passed. Review and merge it in GitHub.</span>
          </p>
        </Group>
      ) : null}
      {ready.length ? (
        <ChangeCard projectId={projectId} plan={plan} ready={ready} busy={busy} onRemoved={setRemoved} />
      ) : null}
      {steps.accept.length ? (
        <Group
          title="Accept first"
          info="The test shows that they help. A tech lead accepts. To reject one, open it."
          action={
            <Button variant={tone('accept')} onClick={() => accept.mutate(steps.accept)}>
              {`Accept ${fixCount(steps.accept.length)}`}
            </Button>
          }
          projectId={projectId}
          fixes={steps.accept}
          onRemoved={setRemoved}
        />
      ) : null}
      {steps.test.length ? (
        <Group
          title="Test first"
          info="Each fix is tested alone on a copy of the database. Your code stays as it is."
          action={
            <Button variant={tone('test')} onClick={() => test.mutate(steps.test)}>
              {`Test ${fixCount(steps.test.length)}`}
            </Button>
          }
          projectId={projectId}
          fixes={steps.test}
          onRemoved={setRemoved}
        />
      ) : null}
      {steps.check.length ? (
        <Group
          title="Check live"
          info="The next requests of your application are compared with those before the change."
          showCode
          projectId={projectId}
          fixes={steps.check}
          onRemoved={setRemoved}
        >
          <p className={styles.live}>
            <Icon name="loader-circle" />
            <span>
              Restart the application and open <code>{steps.check[0]?.endpoint}</code> at least 5 times.{' '}
              {steps.check[0]?.after?.requests ?? 0} of 5 so far.
            </span>
          </p>
        </Group>
      ) : null}
    </div>
  );
}

function Group({
  title,
  info,
  action,
  projectId,
  fixes,
  showCode,
  locked,
  onRemoved,
  children,
}: {
  title: string;
  info: string;
  showCode?: boolean;
  locked?: boolean;
  onRemoved?: (fix: PlannedFix) => void;
  action?: ReactNode;
  projectId: number;
  fixes: PlannedFix[];
  children?: ReactNode;
}) {
  return (
    <section className={styles.group} aria-label={title}>
      <div className={styles.nextHead}>
        <h2>
          {title}
          <InfoTip>{info}</InfoTip>
        </h2>
        {action}
      </div>
      {children}
      <ul className={styles.rows}>
        {fixes.map((f) => (
          <FixRow
            key={f.id}
            projectId={projectId}
            fix={f}
            showCode={showCode}
            locked={locked}
            onRemoved={onRemoved}
          />
        ))}
      </ul>
    </section>
  );
}

function ChangeCard({
  projectId,
  plan,
  ready,
  busy,
  onRemoved,
}: {
  projectId: number;
  plan: FixPlan;
  ready: PlannedFix[];
  busy: boolean;
  onRemoved: (fix: PlannedFix) => void;
}) {
  // What is off, so that a fix that becomes ready is on.
  const [off, setOff] = useState<number[]>([]);
  const [how, setHow] = useState<'pr' | 'agent' | 'hand'>('pr');
  const [asking, setAsking] = useState(false);
  const chosen = ready.filter((f) => !off.includes(f.id));
  const ids = chosen.map((f) => f.id);
  const create = useCreatePullRequest(projectId);
  const changed = useMarkCodeChanged(projectId);
  const none = chosen.length === 0;
  const text = instructionsFor(plan.instructions ?? '', ids);
  return (
    <section className={styles.group} aria-label="Change the code">
      <div className={styles.nextHead}>
        <h2>
          Change the code
          <InfoTip>Only the ticked fixes go into the change. The others stay in the plan.</InfoTip>
        </h2>
        {ready.length > 1 ? (
          <label className={styles.all}>
            <input
              type="checkbox"
              checked={chosen.length === ready.length}
              ref={(el) => {
                if (el) el.indeterminate = !none && chosen.length < ready.length;
              }}
              onChange={() => setOff(chosen.length === ready.length ? ready.map((f) => f.id) : [])}
            />
            {`${chosen.length} of ${ready.length} selected`}
          </label>
        ) : null}
      </div>
      <ul className={styles.rows}>
        {ready.map((f) => (
          <FixRow
            key={f.id}
            projectId={projectId}
            fix={f}
            onRemoved={onRemoved}
            chosen={ids.includes(f.id)}
            onChoose={() => setOff(off.includes(f.id) ? off.filter((x) => x !== f.id) : [...off, f.id])}
          />
        ))}
      </ul>
      <SegmentedControl
        legend="Who changes the code"
        hideLegend
        name="fix-plan-how"
        value={how}
        options={[
          { value: 'pr', label: 'Pull request' },
          { value: 'agent', label: 'Claude Code' },
          { value: 'hand', label: 'By hand' },
        ]}
        onChange={setHow}
      />
      {none ? (
        <p className={styles.note}>Select at least one fix.</p>
      ) : how === 'pr' ? (
        <p className={styles.note}>
          {busy ? (
            `One pull request at a time: merge or close #${plan.pullRequest?.number} first.`
          ) : (
            <>
              Claude Code changes the code in <code>{plan.repository}</code> on a new branch.
            </>
          )}
        </p>
      ) : how === 'agent' ? (
        <div className={styles.agent}>
          <pre>{text}</pre>
        </div>
      ) : (
        chosen.map((f) => (
          <div key={f.id} className={styles.byHand}>
            <span>
              {f.title}
              {f.placeInCode ? <code>{f.placeInCode}</code> : null}
            </span>
            <CodeLine code={f.change} />
          </div>
        ))
      )}
      {how === 'hand' ? null : (
        <div className={styles.actions}>
          {how === 'pr' ? (
            <Button variant="primary" disabled={none || busy} onClick={() => create.mutate(ids)}>
              {none ? 'Create pull request' : `Create pull request with ${fixCount(ids.length)}`}
            </Button>
          ) : (
            <Button
              variant="primary"
              icon="copy"
              disabled={none}
              onClick={() => void copyText(text).then(() => toast.success(S.S02))}
            >
              {none ? 'Copy for Claude Code' : `Copy ${fixCount(ids.length)} for Claude Code`}
            </Button>
          )}
        </div>
      )}
      {how === 'pr' || none ? null : (
        <div className={styles.afterwards}>
          <span>After you have changed the code and restarted the application:</span>
          <Button onClick={() => setAsking(true)}>Check live</Button>
        </div>
      )}
      <ConfirmDialog
        open={asking}
        title={`Is the new code running with ${ids.length === 1 ? 'this fix' : `these ${fixCount(ids.length)}`}?`}
        text="Change the code and restart the application first. Then its new requests are compared with the old ones."
        confirmLabel="Yes, check live"
        cancelLabel="Not yet"
        loading={changed.isPending}
        onCancel={() => setAsking(false)}
        onConfirm={() => changed.mutate(ids, { onSuccess: () => setAsking(false) })}
      />
    </section>
  );
}

/** Prototype only: the real text comes from the platform for the chosen fixes. */
function instructionsFor(text: string, ids: number[]) {
  return text
    .split('\n## ')
    .filter((part) => !part.startsWith('Fix ') || ids.some((id) => part.startsWith(`Fix ${id}:`)))
    .join('\n## ')
    .replace(/fixIds \[[^\]]*\]/, `fixIds [${ids.join(', ')}]`);
}
