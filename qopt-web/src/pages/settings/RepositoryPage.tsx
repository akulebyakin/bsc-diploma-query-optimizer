import { useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  useAddWorkflow,
  useConnectRepository,
  useDisconnectRepository,
  useGitHubSignIn,
  useProject,
  useProjectId,
  useRegisterGitHubApp,
  useRepository,
  useRepositoryChoices,
} from '@/entities/project';
import { useCurrentUser } from '@/entities/session';
import { isApiError, type ProjectRepository } from '@/shared/api';
import { C, ERR, PR, S, V } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  Banner,
  Button,
  ButtonLink,
  Card,
  ConfirmDialog,
  InlineError,
  PageHeader,
  SegmentedControl,
  SelectField,
  SkeletonBlock,
  NextStep,
  TextField,
  toast,
} from '@/shared/ui';
import { FixPath } from '@/entities/fix-plan';
import { settingsCrumbs } from './crumbs';
import styles from './RepositoryPage.module.css';

const TITLE = 'Choose the repository';
const WAY = ['Choose the repository', 'Merge the setup pull request', 'Ready'] as const;
const GITHUB_RUNNER = 'ubuntu-latest';
const OWN_RUNNER = 'self-hosted';
/** One label of a runner; GitHub allows letters, digits, "-", "_" and ".". */
const LABEL = /^[A-Za-z0-9][\w.-]*$/;
const REPOSITORY = /^[A-Za-z0-9-]+\/(?!\.{1,2}$)[A-Za-z0-9._-]+$/;
/** GitHub fills the form in from these parameters. */
const NEW_TOKEN =
  'https://github.com/settings/personal-access-tokens/new?name=qopt&actions=write&contents=write&pull_requests=write&workflows=write';

interface Failure {
  repository?: string;
  token?: string;
  form?: string;
}

function failure(error: unknown, refused?: string): Failure {
  if (!isApiError(error)) return { form: ERR.ERR19('not available') };
  const fields = error.problem.fieldErrors?.map((f) => f.field) ?? [];
  if (fields.includes('repository')) return { repository: V.V19 };
  if (fields.includes('token')) return { token: V.V21 };
  if (error.problem.code === 'GITHUB_UNAVAILABLE') return { form: PR.FAILURE.GITHUB_UNAVAILABLE };
  if (error.status === 403) return { form: ERR.ERR17 };
  if (error.status === 422 && refused) return { form: refused };
  return { form: error.status === 0 ? ERR.ERR13 : ERR.ERR19(error.problem.reference ?? 'not available') };
}

/** SCR-20 Project settings > GitHub: the repository for "Create pull request" in the fix plan (ADR 0092, ADR 0102). */
export function RepositoryPage() {
  const projectId = useProjectId();
  const repository = useRepository(projectId);
  const skeleton = useDelayedFlag(repository.isPending);
  const canManage = useProject(projectId).data?.canManage ?? false;
  const data = repository.data;
  return (
    <>
      <PageHeader title="GitHub" breadcrumbs={settingsCrumbs(projectId, 'GitHub')} />
      <div className={styles.page}>
        {data?.canBeConnected || data?.repository ? (
          <FixPath
            names={WAY}
            label="Connecting GitHub"
            now={!data.repository ? 1 : data.workflowFound && !data.workflowPullRequestUrl ? 4 : 2}
          />
        ) : null}
        {repository.isError ? (
          <InlineError
            noun="repository"
            onRetry={() => void repository.refetch()}
            retrying={repository.isFetching}
          />
        ) : !data ? (
          skeleton ? (
            <SkeletonBlock lines={3} label="Loading repository" />
          ) : null
        ) : data.repository ? (
          <Connected projectId={projectId} repository={data} name={data.repository} canManage={canManage} />
        ) : !data.canBeConnected ? (
          <NextStep
            label="Not switched on here"
            title="This Query Optimizer cannot create pull requests yet"
            note="Its administrator switches it on. Your fixes do not wait for it: Claude Code or By hand work now."
          >
            <ButtonLink variant="primary" to={paths.fixPlan(projectId)}>
              Open Fix plan
            </ButtonLink>
          </NextStep>
        ) : !canManage ? (
          <NextStep
            label="Not connected"
            title="Ask the project owner to connect GitHub"
            note="Owner: A. M. Until then, use Claude Code or By hand in Fix plan."
          >
            <ButtonLink to={paths.fixPlan(projectId)}>Open Fix plan</ButtonLink>
          </NextStep>
        ) : (
          <Connect projectId={projectId} appRegistered={data.appRegistered} />
        )}
      </div>
    </>
  );
}

function Connect({ projectId, appRegistered }: { projectId: number; appRegistered: boolean }) {
  const isAdmin = useCurrentUser()?.roles.includes('ADMINISTRATOR') ?? false;
  const notFinished = useSearchParams()[0].get('github') === 'failed';
  const [withToken, setWithToken] = useState(false);
  const register = useRegisterGitHubApp(projectId);
  const byToken = !appRegistered && (!isAdmin || withToken);
  const createApp = (label: string, variant: 'primary' | 'secondary') => (
    <Button variant={variant} loading={register.isPending} onClick={() => register.mutate()}>
      {label}
    </Button>
  );
  return (
    <Card title={TITLE} info={appRegistered || byToken ? PR.ABOUT : `${PR.ABOUT} ${PR.APP_HINT}`}>
      <div className={styles.form}>
        {register.isError ? <Banner tone="error">{failure(register.error).form}</Banner> : null}
        {notFinished ? (
          <Banner
            tone="error"
            action={isAdmin && appRegistered ? createApp('New GitHub App', 'secondary') : undefined}
          >
            {PR.NOT_FINISHED}
          </Banner>
        ) : null}
        {appRegistered ? (
          <Choose projectId={projectId} />
        ) : byToken ? (
          <TokenForm projectId={projectId} />
        ) : (
          <div className={styles.actions}>
            {createApp('Connect GitHub', 'primary')}
            <Button variant="ghost" onClick={() => setWithToken(true)}>
              Use a token
            </Button>
          </div>
        )}
      </div>
    </Card>
  );
}

/** Sign-in at GitHub, then one of the repositories of the GitHub App. */
function Choose({ projectId }: { projectId: number }) {
  const choices = useRepositoryChoices(projectId, true);
  const signIn = useGitHubSignIn(projectId);
  const connect = useConnectRepository(projectId);
  const [chosen, setChosen] = useState('');
  const [errors, setErrors] = useState<Failure>({});
  if (choices.isError)
    return (
      <InlineError noun="repositories" onRetry={() => void choices.refetch()} retrying={choices.isFetching} />
    );
  if (!choices.data) return <SkeletonBlock lines={2} label="Loading repositories" />;
  const { signedIn, repositories, installationUrl } = choices.data;
  if (!signedIn)
    return (
      <>
        {signIn.isError ? <Banner tone="error">{failure(signIn.error).form}</Banner> : null}
        <p>You sign in to GitHub and pick one repository. Query Optimizer never merges.</p>
        <div className={styles.actions}>
          <Button variant="primary" loading={signIn.isPending} onClick={() => signIn.mutate()}>
            Connect GitHub
          </Button>
        </div>
      </>
    );
  const repository = chosen || (repositories.length === 1 ? (repositories[0]?.repository ?? '') : '');
  return (
    <form
      className={styles.form}
      noValidate
      onSubmit={(e) => {
        e.preventDefault();
        setErrors(repository ? {} : { repository: V.V24 });
        if (!repository) return;
        connect.mutate(
          { repository },
          {
            onSuccess: () => toast.success(S.S10),
            onError: (error) => {
              const failed = failure(error);
              // GitHub does not know this person any more: back to the sign-in
              if (failed.token) void choices.refetch();
              setErrors(failed.token ? { form: PR.NOT_FINISHED } : failed);
            },
          },
        );
      }}
    >
      {errors.form ? <Banner tone="error">{errors.form}</Banner> : null}
      <SelectField
        label="Repository"
        hint={PR.CHOICE_HINT}
        placeholder={repositories.length ? 'Choose' : 'None yet'}
        options={repositories.map((r) => ({
          value: r.repository,
          label: r.privateRepository ? `${r.repository} (private)` : r.repository,
        }))}
        value={repository}
        error={errors.repository}
        onChange={(e) => setChosen(e.target.value)}
      />
      <div className={styles.actions}>
        <Button variant="primary" type="submit" loading={connect.isPending}>
          Connect
        </Button>
        {installationUrl ? (
          <a href={installationUrl} target="_blank" rel="noreferrer">
            Add repositories
          </a>
        ) : null}
      </div>
    </form>
  );
}

/** For a platform without a GitHub App. */
function TokenForm({ projectId }: { projectId: number }) {
  const connect = useConnectRepository(projectId);
  const [name, setName] = useState('');
  const [token, setToken] = useState('');
  const [errors, setErrors] = useState<Failure>({});

  return (
    <form
      className={styles.form}
      noValidate
      onSubmit={(e) => {
        e.preventDefault();
        const repository = name
          .trim()
          .replace(/^https:\/\/github\.com\//, '')
          .replace(/(\.git)?\/?$/, '');
        const found = {
          ...(REPOSITORY.test(repository) ? {} : { repository: V.V18 }),
          ...(/^\w+$/.test(token.trim()) ? {} : { token: V.V20 }),
        };
        setErrors(found);
        if (Object.keys(found).length) return;
        connect.mutate(
          { repository, token: token.trim() },
          { onSuccess: () => toast.success(S.S10), onError: (error) => setErrors(failure(error)) },
        );
      }}
    >
      {errors.form ? <Banner tone="error">{errors.form}</Banner> : null}
      <TextField
        label="Repository"
        placeholder="owner/name"
        autoComplete="off"
        value={name}
        error={errors.repository}
        onChange={(e) => setName(e.target.value)}
      />
      <TextField
        label="Token"
        type="password"
        autoComplete="off"
        hint={PR.TOKEN_HINT}
        value={token}
        error={errors.token}
        onChange={(e) => setToken(e.target.value)}
      />
      <div className={styles.actions}>
        <Button variant="primary" type="submit" loading={connect.isPending}>
          Connect
        </Button>
        <a href={NEW_TOKEN} target="_blank" rel="noreferrer">
          Create a token
        </a>
      </div>
    </form>
  );
}

function Connected({
  projectId,
  repository: { baseBranch, workflowFound, workflowPullRequestUrl },
  name,
  canManage,
}: {
  projectId: number;
  repository: ProjectRepository;
  name: string;
  canManage: boolean;
}) {
  const [asking, setAsking] = useState(false);
  const [changing, setChanging] = useState(false);
  const disconnect = useDisconnectRepository(projectId);
  const github = `https://github.com/${name}`;
  return (
    <>
      {workflowFound && !workflowPullRequestUrl && !changing ? (
        <NextStep turn="done" title="GitHub is ready" note="Fix plan can now create pull requests.">
          <ButtonLink variant="primary" to={paths.fixPlan(projectId)}>
            Open Fix plan
          </ButtonLink>
        </NextStep>
      ) : null}
      <Card title="Repository" info={PR.ABOUT}>
        <div className={styles.connected}>
          <p>
            <a href={github} target="_blank" rel="noreferrer">
              {name}
            </a>
            , pull requests go to <code>{baseBranch}</code>
          </p>
          {canManage ? (
            <div className={styles.actions}>
              {workflowFound && !workflowPullRequestUrl && !changing ? (
                <Button onClick={() => setChanging(true)}>Change runner</Button>
              ) : null}
              <Button onClick={() => setAsking(true)}>Disconnect</Button>
            </div>
          ) : null}
        </div>
      </Card>
      {workflowPullRequestUrl && !changing ? (
        <NextStep
          turn="you"
          title="Two things in GitHub"
          note="1. Add the key for Claude Code as a secret. 2. Merge the setup pull request. This page notices it by itself."
        >
          <div className={styles.actions}>
            <ButtonLink
              to={`${github}/settings/secrets/actions/new`}
              target="_blank"
              rel="noreferrer"
              icon="external-link"
            >
              1. Add secret
            </ButtonLink>
            <ButtonLink
              to={workflowPullRequestUrl}
              target="_blank"
              rel="noreferrer"
              icon="external-link"
              variant="primary"
            >
              2. Merge pull request
            </ButtonLink>
            {canManage ? (
              <Button variant="ghost" onClick={() => setChanging(true)}>
                Change runner
              </Button>
            ) : null}
          </div>
        </NextStep>
      ) : workflowFound && !changing ? null : canManage ? (
        <Workflow
          projectId={projectId}
          github={github}
          title={workflowFound ? 'Change runner' : 'Add the setup file'}
          onCancel={changing ? () => setChanging(false) : undefined}
          onDone={() => setChanging(false)}
        />
      ) : (
        <Banner tone="info">{PR.WORKFLOW_ASK_OWNER}</Banner>
      )}
      <ConfirmDialog
        open={asking}
        title="Disconnect the repository?"
        text={C.C07.text}
        confirmLabel={C.C07.confirm}
        cancelLabel={C.C07.cancel}
        danger
        loading={disconnect.isPending}
        onCancel={() => setAsking(false)}
        onConfirm={() => disconnect.mutate(undefined, { onSettled: () => setAsking(false) })}
      />
    </>
  );
}

/** The pull request with the workflow for the chosen runner; a person merges it. */
function Workflow({
  projectId,
  github,
  title,
  onCancel,
  onDone,
}: {
  projectId: number;
  github: string;
  title: string;
  onCancel: (() => void) | undefined;
  onDone: () => void;
}) {
  const add = useAddWorkflow(projectId);
  const [runner, setRunner] = useState<'github' | 'own'>('github');
  const [labels, setLabels] = useState(OWN_RUNNER);
  const [error, setError] = useState<string>();
  const own = runner === 'own';
  return (
    <Card title={title} info={PR.WORKFLOW_HINT}>
      <form
        className={styles.form}
        noValidate
        onSubmit={(e) => {
          e.preventDefault();
          const runnerLabels = own
            ? labels
                .split(',')
                .map((label) => label.trim())
                .filter(Boolean)
            : [GITHUB_RUNNER];
          const valid = runnerLabels.length > 0 && runnerLabels.every((label) => LABEL.test(label));
          setError(valid ? undefined : V.V22);
          if (valid) add.mutate({ runnerLabels }, { onSuccess: onDone });
        }}
      >
        {add.isError ? <Banner tone="error">{failure(add.error, PR.WORKFLOW_REFUSED).form}</Banner> : null}
        <SegmentedControl
          legend="Runner"
          name="runner"
          value={runner}
          options={[
            { value: 'github', label: 'GitHub' },
            { value: 'own', label: 'Own runner' },
          ]}
          onChange={setRunner}
        />
        {own ? (
          <TextField
            label="Labels"
            autoComplete="off"
            hint={PR.RUNNER_HINT}
            value={labels}
            error={error}
            onChange={(e) => setLabels(e.target.value)}
          />
        ) : null}
        <div className={styles.actions}>
          <Button variant="primary" type="submit" loading={add.isPending}>
            Create pull request
          </Button>
          {onCancel ? (
            <Button variant="ghost" onClick={onCancel}>
              Cancel
            </Button>
          ) : null}
          {own ? (
            <a href={`${github}/settings/actions/runners/new`} target="_blank" rel="noreferrer">
              Add a runner
            </a>
          ) : null}
        </div>
      </form>
    </Card>
  );
}
