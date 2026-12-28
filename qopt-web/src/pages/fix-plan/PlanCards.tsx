import { useState, type ReactNode } from 'react';
import { useCreatePullRequest, useMarkCodeChanged } from '@/entities/fix-plan';
import { useAcceptFixes, useTestFixes } from '@/features/plan-fix';
import type { FixPlan, PlannedFix } from '@/shared/api';
import { S } from '@/shared/config/messages';
import { formatTime } from '@/shared/lib/format';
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
  TextField,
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
  const running = pr?.status === 'RUNNING';
  // Prototype: the platform already stores who started it, the API does not send it yet.
  const by = (pr as { startedBy?: string } | null)?.startedBy ?? 'D. K.';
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
      {busy && localStorage.getItem('mockup.second') ? (
        <Banner tone="info">
          <b>{by} started a pull request first.</b> Yours did not start. Your fixes stay selected for the next
          one.
        </Banner>
      ) : null}
      {busy ? (
        <Group
          title={running ? 'Claude Code is changing the code' : `Pull request #${pr.number}`}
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
            <Icon name={running ? 'loader-circle' : 'circle-check'} />
            <span>
              {`Started by ${by} at ${formatTime(pr.startedAt)}. `}
              {running ? 'Usually takes several minutes.' : 'Checks passed. Review and merge it in GitHub.'}
            </span>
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
        <LiveCard
          merged={pr?.status === 'MERGED' ? (pr.number ?? null) : null}
          projectId={projectId}
          fixes={steps.check}
          onRemoved={setRemoved}
          lead={!busy && !ready.length && !steps.accept.length && !steps.test.length}
        />
      ) : null}
      {steps.done.length ? (
        <Group
          title={`${fixCount(steps.done.length)} ${steps.done.length === 1 ? 'works' : 'work'} live`}
          info="Shown by the new requests of your application. Other traffic can change the numbers too."
          projectId={projectId}
          fixes={steps.done}
          onRemoved={setRemoved}
        />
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

/** Prototype: the address and "restarted" would come from the project and from the first start after the change. */
function LiveCard({
  projectId,
  fixes,
  onRemoved,
  lead,
  merged,
}: {
  projectId: number;
  fixes: PlannedFix[];
  onRemoved: (fix: PlannedFix) => void;
  lead: boolean;
  /** Number of the merged pull request. */
  merged: number | null;
}) {
  const [address, setAddress] = useState(localStorage.getItem('mockup.address') ?? '');
  const [draft, setDraft] = useState('');
  const restarted = fixes.some((f) => f.after);
  const waiting = merged !== null && !restarted;
  return (
    <section className={styles.group} aria-label="Check live">
      <div className={styles.nextHead}>
        <h2>
          {waiting ? 'Merged, waiting for the new version' : 'Check live'}
          <InfoTip>The new requests of your application are compared with those before the change.</InfoTip>
        </h2>
        {address && !waiting ? (
          <span className={styles.address}>
            Your application: <code>{address}</code>
            <Button variant="ghost" onClick={() => setAddress('')}>
              Change
            </Button>
          </span>
        ) : null}
      </div>
      <p className={styles.live}>
        <Icon name={restarted ? 'circle-check' : 'loader-circle'} />
        <span>
          {restarted
            ? 'Your application has restarted.'
            : waiting
              ? `Pull request #${merged} is merged, but your application has not started again since. Deploy it, then the check begins by itself.`
              : 'Restart your application with the new code.'}
        </span>
      </p>
      {address || waiting ? null : (
        <form
          className={styles.ask}
          onSubmit={(e) => {
            e.preventDefault();
            setAddress(draft);
          }}
        >
          <TextField
            label="Where does your application run?"
            hint="Asked once per project, to make links to its pages."
            placeholder="http://localhost:8080"
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
          />
          <Button type="submit">Save</Button>
        </form>
      )}
      <ul className={styles.rows}>
        {fixes.map((f) => (
          <FixRow
            key={f.id}
            projectId={projectId}
            fix={f}
            showCode={!waiting}
            waiting={waiting}
            onRemoved={onRemoved}
          >
            {waiting ? null : <ToDo fix={f} address={address} lead={lead} />}
          </FixRow>
        ))}
      </ul>
    </section>
  );
}

function ToDo({ fix, address, lead }: { fix: PlannedFix; address: string; lead: boolean }) {
  const [method = '', path = ''] = (fix.endpoint ?? '').split(' ');
  const get = method === 'GET';
  const need = fix.suggestion?.kind === 'CREATE_INDEX' ? 5 : 1;
  const seen = Math.min(need, fix.after?.requests ?? 0);
  const url = address + path;
  return (
    <div className={styles.todo}>
      <b>
        {get
          ? `Open this page of your application ${need === 1 ? 'once' : `${need} times`}`
          : `Do this in your application ${need === 1 ? 'once' : `${need} times`}: send the form or request`}
      </b>
      {get ? (
        <div className={styles.link}>
          <CodeLine code={url} copyLabel="Copy the address" />
          {address && !path.includes('{') ? (
            <ButtonLink
              to={url}
              target="_blank"
              rel="noreferrer"
              icon="external-link"
              variant={lead ? 'primary' : 'secondary'}
            >
              Open page
            </ButtonLink>
          ) : null}
        </div>
      ) : (
        <code>
          {method} {path}
        </code>
      )}
      <span className={styles.note}>
        {get
          ? 'If the page needs parameters, add them as you usually do. Query Optimizer does not record them.'
          : 'It changes data, so there is no link to open.'}
      </span>
      <span className={styles.seen}>
        <span aria-hidden="true">
          {Array.from({ length: need }, (_, i) => (
            <i key={i} className={i < seen ? styles.on : undefined} />
          ))}
        </span>
        {`${seen} of ${need} seen`}
      </span>
    </div>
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
            plan.pullRequest?.number ? (
              `One pull request at a time: merge or close #${plan.pullRequest.number} first.`
            ) : (
              'One pull request at a time: wait until this one is merged or closed.'
            )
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
