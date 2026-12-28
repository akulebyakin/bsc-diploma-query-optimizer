import { useState, type ReactNode } from 'react';
import { Link } from 'react-router';
import {
  count,
  FixChange,
  fixCount,
  shortTitle,
  useAddPlannedFix,
  useCreatePullRequest,
  useMarkCodeChanged,
  useSetApplicationUrl,
} from '@/entities/fix-plan';
import { useProject } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import type { FixPlan, PlannedFix, PullRequest } from '@/shared/api';
import { ERR, PR, S } from '@/shared/config/messages';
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
} from '@/shared/ui';
import { FixRow } from './FixRow';
import { canGoIntoCode, instructionsFor, tickedAtFirst, untested, type PlanSteps } from './model';
import styles from './FixPlanPage.module.css';

const CHECKS = {
  NONE: { icon: 'circle', text: 'Review and merge it in GitHub.' },
  RUNNING: { icon: 'loader-circle', text: 'Checks are running.' },
  PASSED: { icon: 'circle-check', text: 'Checks passed. Merge it in GitHub.' },
  FAILED: { icon: 'circle-x', text: 'Checks failed. See why in GitHub.' },
} as const;

/** The fixes by what happens to them now: change of the code, pull request, live check (ADR 0107, ADR 0110). */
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
  const inPr = busy ? steps.change.filter((f) => pr.fixIds.includes(f.id)) : [];
  const ready = steps.change.filter((f) => !inPr.includes(f));
  const failed =
    (pr?.status === 'FAILED' || pr?.status === 'CLOSED') && ready.some((f) => pr.fixIds.includes(f.id));
  const [removed, setRemoved] = useState<PlannedFix | null>(null);
  const add = useAddPlannedFix(projectId);
  const by = pr?.startedBy ? `Started by ${pr.startedBy} at` : 'Started at';
  // A fix is checked once the application runs the new code; a merged one waits for the deployment.
  const deploying = steps.check.filter((f) => f.mergedPullRequest && !f.restartedAt && !f.after);
  const live = steps.check.filter((f) => !deploying.includes(f));
  return (
    <div className={styles.cards}>
      {removed ? (
        <Banner
          tone="info"
          action={
            <Button
              loading={add.isPending}
              onClick={() =>
                add.mutate(
                  removed.suggestion
                    ? { suggestionId: removed.suggestion.id }
                    : { problemId: removed.problemId },
                  { onSuccess: () => setRemoved(null) },
                )
              }
            >
              Undo
            </Button>
          }
        >
          <b>{shortTitle(removed.title)}</b> is out of the plan. Your code did not change.
        </Banner>
      ) : null}
      {pr && failed ? <PullRequestProblem projectId={projectId} pullRequest={pr} /> : null}
      {pr && busy ? (
        <Group
          id="change"
          title={running ? 'Claude Code is changing the code' : `Pull request #${pr.number}`}
          info={`${by} ${formatTime(pr.startedAt)}. ${running ? 'Usually takes several minutes.' : 'Query Optimizer never merges.'}`}
          action={pr.url ? <OpenInGitHub url={pr.url} variant={running ? 'secondary' : 'primary'} /> : null}
          projectId={projectId}
          fixes={inPr}
          locked
        >
          <p className={styles.live}>
            <Icon name={running ? 'loader-circle' : CHECKS[pr.checks].icon} />
            {running ? 'The pull request opens by itself.' : CHECKS[pr.checks].text}
          </p>
        </Group>
      ) : null}
      {ready.length ? (
        <ChangeCard projectId={projectId} plan={plan} ready={ready} busy={busy} onRemoved={setRemoved} />
      ) : null}
      {deploying.length ? (
        <Group
          id={live.length ? undefined : 'live'}
          title="Merged, waiting for the new version"
          info="The check begins by itself after the application starts with the new code."
          projectId={projectId}
          fixes={deploying}
          waiting
          onRemoved={setRemoved}
        >
          <p className={styles.live}>
            <Icon name="circle" />
            Deploy your application
          </p>
        </Group>
      ) : null}
      {live.length ? (
        <LiveCard
          projectId={projectId}
          address={plan.applicationUrl ?? null}
          fixes={live}
          onRemoved={setRemoved}
          lead={!busy && !ready.length}
        />
      ) : null}
    </div>
  );
}

function OpenInGitHub({ url, variant }: { url: string; variant?: 'primary' | 'secondary' }) {
  return (
    <ButtonLink to={url} target="_blank" rel="noreferrer" icon="external-link" variant={variant}>
      Open in GitHub
    </ButtonLink>
  );
}

/** Why the last attempt gave no merged pull request (ADR 0092). */
function PullRequestProblem({
  projectId,
  pullRequest: { status, failure, number, url },
}: {
  projectId: number;
  pullRequest: PullRequest;
}) {
  const canManage = useProject(projectId).data?.canManage;
  if (status === 'CLOSED')
    return (
      <Banner tone="info" action={url ? <OpenInGitHub url={url} /> : undefined}>
        {PR.CLOSED(number)}
      </Banner>
    );
  const settings = failure === 'NO_ACCESS' || failure === 'WORKFLOW_MISSING';
  return (
    <Banner
      tone="error"
      action={
        settings ? (
          canManage ? (
            <ButtonLink to={paths.repository(projectId)}>Open settings</ButtonLink>
          ) : undefined
        ) : url ? (
          <OpenInGitHub url={url} />
        ) : undefined
      }
    >
      {PR.FAILURE[failure ?? 'GITHUB_UNAVAILABLE']}
    </Banner>
  );
}

function Group({
  id,
  title,
  info,
  action,
  projectId,
  fixes,
  waiting,
  locked,
  onRemoved,
  children,
}: {
  id?: string;
  title: string;
  info: string;
  waiting?: boolean;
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
            waiting={waiting}
            locked={locked}
            onRemoved={onRemoved}
          />
        ))}
      </ul>
    </section>
  );
}

/** What to do until enough new requests came; the platform counts them from the first start with the new code. */
function LiveCard({
  projectId,
  address,
  fixes,
  onRemoved,
  lead,
}: {
  projectId: number;
  address: string | null;
  fixes: PlannedFix[];
  onRemoved: (fix: PlannedFix) => void;
  /** "Open page" is the next step of the whole plan. */
  lead: boolean;
}) {
  const save = useSetApplicationUrl(projectId);
  const mayChange = can(useCurrentUser(), 'verify');
  const [changing, setChanging] = useState(false);
  const [draft, setDraft] = useState('');
  const [error, setError] = useState<string>();
  const restarted = fixes.every((f) => f.restartedAt ?? f.after);
  const pages = fixes.some((f) => f.endpoint?.startsWith('GET '));
  return (
    <section id="live" className={styles.group} aria-label="Check live">
      <div className={styles.nextHead}>
        <h2>
          Check live
          <InfoTip>
            The new requests of your application are compared with those before the change. The check begins
            by itself after the restart.
          </InfoTip>
        </h2>
        {address && !changing ? (
          <span className={styles.address}>
            <code>{address}</code>
            {mayChange ? (
              <Button
                variant="ghost"
                onClick={() => {
                  setDraft(address);
                  setChanging(true);
                }}
              >
                Change address
              </Button>
            ) : null}
          </span>
        ) : null}
      </div>
      {restarted ? (
        <p className={styles.live}>
          <Icon name="circle-check" />
          Your application runs the new code
        </p>
      ) : null}
      {mayChange && pages && (changing || !address) ? (
        <form
          className={styles.ask}
          noValidate
          onSubmit={(e) => {
            e.preventDefault();
            const url = draft.trim().replace(/\/+$/, '');
            if (url && !/^https?:\/\/[^\s/]\S*$/.test(url)) {
              setError('Start with http:// or https://');
              return;
            }
            setError(undefined);
            save.mutate(url || null, { onSuccess: () => setChanging(false) });
          }}
        >
          <TextField
            label="Where does your application run?"
            hint="Asked once per project, to make links to its pages."
            placeholder="http://localhost:8080"
            inputMode="url"
            maxLength={300}
            error={error}
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
          />
          <Button type="submit" loading={save.isPending}>
            Save
          </Button>
        </form>
      ) : null}
      <ul className={styles.rows}>
        {fixes.map((f) => (
          <FixRow key={f.id} projectId={projectId} fix={f} checked onRemoved={onRemoved}>
            {f.endpoint ? <ToDo fix={f} address={address ?? ''} lead={lead} /> : null}
          </FixRow>
        ))}
      </ul>
    </section>
  );
}

function ToDo({ fix, address, lead }: { fix: PlannedFix; address: string; lead: boolean }) {
  const [method = '', path = ''] = (fix.endpoint ?? '').split(' ');
  const get = method === 'GET';
  const need = Math.max(1, fix.liveNeeded);
  const seen = Math.min(need, fix.liveSeen);
  const url = address + path;
  return (
    <div className={styles.todo}>
      <b>
        {get
          ? `Open this page ${need === 1 ? 'once' : `${need} times`}`
          : `Send this form or request ${need === 1 ? 'once' : `${need} times`}`}
        <InfoTip>
          {get
            ? 'If the page needs parameters, add them as you usually do. Query Optimizer does not record them.'
            : 'It changes data, so there is no link to open.'}
        </InfoTip>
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
  // What the user ticked or unticked; the rest follows the state of the fix.
  const [own, setOwn] = useState<Record<number, boolean>>({});
  const may = ready.filter(canGoIntoCode);
  const [how, setHow] = useState<'pr' | 'agent' | 'hand'>(plan.repository && !busy ? 'pr' : 'agent');
  const [asking, setAsking] = useState(false);
  const chosen = may.filter((f) => own[f.id] ?? tickedAtFirst(f));
  const notTested = chosen.filter(untested).length;
  const ids = chosen.map((f) => f.id);
  const create = useCreatePullRequest(projectId);
  const changed = useMarkCodeChanged(projectId);
  const none = chosen.length === 0;
  const mayChange = can(useCurrentUser(), 'verify');
  const project = useProject(projectId).data;
  const canManage = project?.canManage;
  const noCopy = project?.hasSnapshot === false;
  const requests = [...new Set(ready.map((f) => f.endpoint ?? ''))];
  const text = instructionsFor(plan.instructions ?? '', ids);
  return (
    <section id="change" className={styles.group} aria-label="Change the code">
      <div className={styles.nextHead}>
        <h2>
          Change the code
          <InfoTip>
            Only the ticked fixes go into the change, the others stay in the plan. Test a fix first where you
            can: the test shows its effect before you change the code. For a pull request Claude Code changes
            the code on a new branch{plan.repository ? <> of {plan.repository}</> : null}.
          </InfoTip>
        </h2>
        {may.length > 1 ? (
          <label className={styles.all}>
            <input
              type="checkbox"
              checked={chosen.length === may.length}
              ref={(el) => {
                if (el) el.indeterminate = !none && chosen.length < may.length;
              }}
              onChange={() => setOwn(Object.fromEntries(may.map((f) => [f.id, chosen.length < may.length])))}
            />
            {`${chosen.length} of ${may.length} selected`}
          </label>
        ) : null}
      </div>
      {noCopy && ready.some((f) => f.step === 'TEST') ? (
        <p className={styles.noCopy}>
          <Icon name="circle-alert" />
          <span>To test fixes, this project needs a database copy.</span>
          <Link to={paths.snapshots(projectId)}>Add a database copy</Link>
        </p>
      ) : null}
      {requests.map((endpoint) => (
        <div key={endpoint} className={styles.request}>
          {endpoint ? <code>{endpoint}</code> : null}
          <ul className={styles.rows} aria-label={endpoint || 'Fixes'}>
            {ready
              .filter((f) => (f.endpoint ?? '') === endpoint)
              .map((f) => (
                <FixRow
                  key={f.id}
                  projectId={projectId}
                  fix={f}
                  onRemoved={onRemoved}
                  chosen={ids.includes(f.id)}
                  onChoose={
                    canGoIntoCode(f) ? () => setOwn({ ...own, [f.id]: !ids.includes(f.id) }) : undefined
                  }
                />
              ))}
          </ul>
        </div>
      ))}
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
            <b>GitHub is not connected</b>
            <InfoTip>Connect it once per project. Claude Code and By hand work without it.</InfoTip>
          </span>
          {canManage ? (
            <ButtonLink to={paths.repository(projectId)} variant="primary">
              Connect GitHub
            </ButtonLink>
          ) : (
            'Ask the owner of the project.'
          )}
        </div>
      ) : how === 'pr' ? (
        busy ? (
          <p>
            {plan.pullRequest?.number
              ? `Merge or close #${plan.pullRequest.number} first`
              : 'Wait for the current pull request'}
          </p>
        ) : null
      ) : how === 'agent' ? (
        <div className={styles.agent}>
          {/* Focusable so keyboard users can scroll it (axe scrollable-region-focusable). */}
          {/* eslint-disable-next-line jsx-a11y/no-noninteractive-tabindex -- see the line above */}
          <pre tabIndex={0} aria-label="Text for Claude Code">
            {text}
          </pre>
        </div>
      ) : (
        chosen.map((f) => (
          <div key={f.id} className={styles.byHand}>
            <span>
              {shortTitle(f.title)}
              {f.placeInCode ? <code>{f.placeInCode}</code> : null}
            </span>
            <FixChange title={shortTitle(f.title)} change={f.change} kind={f.suggestion?.kind} />
          </div>
        ))
      )}
      {notTested ? (
        <p className={styles.live}>
          <Icon name="triangle-alert" />
          {`${count(notTested, 'fix is', 'fixes are')} not tested.${how === 'pr' ? ' The pull request will say so.' : ''}`}
        </p>
      ) : null}
      {how === 'hand' || (how === 'pr' && !plan.repository) ? null : (
        <div className={styles.actions}>
          {how === 'pr' ? (
            <Button
              variant="primary"
              loading={create.isPending}
              disabled={none || busy || !mayChange}
              onClick={() => create.mutate(ids)}
            >
              {none ? 'Create pull request' : `Create pull request with ${fixCount(ids.length)}`}
            </Button>
          ) : (
            <Button
              variant="primary"
              icon="copy"
              disabled={none}
              onClick={() =>
                void copyText(text).then((ok) => (ok ? toast.success(S.S02) : toast.error(ERR.ERR04)))
              }
            >
              {none ? 'Copy for Claude Code' : `Copy ${fixCount(ids.length)} for Claude Code`}
            </Button>
          )}
        </div>
      )}
      {how === 'pr' || none || !mayChange ? null : (
        <div className={styles.afterwards}>
          <span>
            <b>Code changed and application restarted?</b>
          </span>
          <Button onClick={() => setAsking(true)}>Check live</Button>
        </div>
      )}
      <ConfirmDialog
        open={asking}
        title={`Is the new code running with ${ids.length === 1 ? 'this fix' : `these ${fixCount(ids.length)}`}?`}
        text="Change the code and restart the application first."
        confirmLabel="Yes, check live"
        cancelLabel="Not yet"
        loading={changed.isPending}
        onCancel={() => setAsking(false)}
        onConfirm={() => changed.mutate(ids, { onSuccess: () => setAsking(false) })}
      />
    </section>
  );
}
