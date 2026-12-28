import { useState, type ReactNode } from 'react';
import { useCreatePullRequest, useMarkCodeChanged } from '@/entities/fix-plan';
import type { FixPlan, PlannedFix } from '@/shared/api';
import { S } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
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
  TurnTag,
  type Turn,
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
  const testing = plan.fixes.filter((f) => ['TEST', 'TESTING', 'ACCEPT', 'NO_EFFECT'].includes(f.step));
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
      {testing.length ? (
        <Group
          id="test"
          title="Test"
          turn={testing.some((f) => f.step === 'TESTING') ? 'site' : 'you'}
          info="Every fix is tested alone on a copy of the database, one after another. You can close this page."
          projectId={projectId}
          fixes={testing}
          onRemoved={setRemoved}
        />
      ) : null}
      {busy ? (
        <Group
          id="change"
          title={running ? 'Claude Code is changing the code' : `Pull request #${pr.number}`}
          turn={running ? 'site' : 'you'}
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
      {steps.check.length ? (
        <LiveCard
          merged={pr?.status === 'MERGED' ? (pr.number ?? null) : null}
          projectId={projectId}
          fixes={steps.check}
          onRemoved={setRemoved}
          lead={!busy && !ready.length}
        />
      ) : null}
    </div>
  );
}

function Group({
  id,
  title,
  turn,
  info,
  action,
  projectId,
  fixes,
  showCode,
  locked,
  onRemoved,
  children,
}: {
  id?: string;
  title: string;
  turn: Turn;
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
    <section id={id} className={styles.group} aria-label={title}>
      <div className={styles.nextHead}>
        <h2>
          {title}
          <InfoTip>{info}</InfoTip>
          <TurnTag turn={turn} />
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
    <section id="live" className={styles.group} aria-label="Check live">
      <div className={styles.nextHead}>
        <h2>
          {waiting ? 'Merged, waiting for the new version' : 'Check live'}
          <InfoTip>The new requests of your application are compared with those before the change.</InfoTip>
          <TurnTag turn="you" />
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
        <Icon name={restarted ? 'circle-check' : 'circle'} />
        <span>
          {restarted
            ? 'Your application runs the new code. Now it needs some requests to compare.'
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
    <section id="change" className={styles.group} aria-label="Change the code">
      <div className={styles.nextHead}>
        <h2>
          Change the code
          <InfoTip>Only the ticked fixes go into the change. The others stay in the plan.</InfoTip>
          {busy ? null : <TurnTag turn="you" />}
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
      ) : how === 'pr' && !plan.repository ? (
        <div className={styles.connect}>
          <span>
            <b>Connect the GitHub repository of this project once.</b>
            <span className={styles.note}>Or choose Claude Code or By hand: they need no connection.</span>
          </span>
          <ButtonLink to={paths.repository(projectId)} variant="primary">
            Connect GitHub
          </ButtonLink>
        </div>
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
      {how === 'hand' || (how === 'pr' && !plan.repository) ? null : (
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
          <span>
            <b>Last step, after the code is changed and the application is restarted</b>
          </span>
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
