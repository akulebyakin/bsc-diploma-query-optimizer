import { useState } from 'react';
import {
  useConnectRepository,
  useDisconnectRepository,
  useProject,
  useProjectId,
  useRepository,
} from '@/entities/project';
import { isApiError, type ProjectRepository } from '@/shared/api';
import { C, ERR, PR, S, V } from '@/shared/config/messages';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  Banner,
  Button,
  ButtonLink,
  Card,
  CodeBlock,
  ConfirmDialog,
  InlineError,
  PageHeader,
  SkeletonBlock,
  TextField,
  toast,
} from '@/shared/ui';
import { SettingsTabs } from './SettingsTabs';
import workflow from './qopt-fix.yml?raw';
import styles from './RepositoryPage.module.css';

const FILE = '.github/workflows/qopt-fix.yml';
const GITHUB_RUNNER = 'ubuntu-latest';
/** One label of a runner; GitHub allows letters, digits, "-", "_" and ".". */
const LABEL = /^[A-Za-z0-9][\w.-]*$/;
const REPOSITORY = /^[A-Za-z0-9-]+\/(?!\.{1,2}$)[A-Za-z0-9._-]+$/;
/** GitHub fills the form in from these parameters. */
const NEW_TOKEN =
  'https://github.com/settings/personal-access-tokens/new?name=qopt&actions=write&contents=write&pull_requests=write';

/** `runs-on` of the workflow: one label, or a list for an own runner; null when a label is not valid. */
function runsOn(runner: string): string | null {
  const labels = runner
    .split(',')
    .map((label) => label.trim())
    .filter(Boolean);
  if (!labels.length) return GITHUB_RUNNER;
  if (!labels.every((label) => LABEL.test(label))) return null;
  return labels.length === 1 ? labels.join() : `[${labels.join(', ')}]`;
}

/** SCR-20 Project settings > GitHub: the repository for "Create pull request" in the fix plan (ADR 0092). */
export function RepositoryPage() {
  const projectId = useProjectId();
  const repository = useRepository(projectId);
  const skeleton = useDelayedFlag(repository.isPending);
  const canManage = useProject(projectId).data?.canManage ?? false;
  const data = repository.data;
  return (
    <>
      <PageHeader title="Project settings" />
      <SettingsTabs projectId={projectId} />
      <div className={styles.page}>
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
        ) : !canManage ? (
          <Card title="GitHub repository (beta)">
            <p>{PR.ASK_OWNER}</p>
          </Card>
        ) : data.canBeConnected ? (
          <Connect projectId={projectId} />
        ) : (
          <Banner tone="info">{PR.NO_SECRET}</Banner>
        )}
      </div>
    </>
  );
}

function Connect({ projectId }: { projectId: number }) {
  const connect = useConnectRepository(projectId);
  const [name, setName] = useState('');
  const [token, setToken] = useState('');
  const [errors, setErrors] = useState<{ repository?: string; token?: string; form?: string }>({});

  const failed = (error: unknown) => {
    if (!isApiError(error)) return { form: ERR.ERR19('not available') };
    const fields = error.problem.fieldErrors?.map((f) => f.field) ?? [];
    if (fields.includes('repository')) return { repository: V.V19 };
    if (fields.includes('token')) return { token: V.V21 };
    if (error.problem.code === 'GITHUB_UNAVAILABLE') return { form: PR.FAILURE.GITHUB_UNAVAILABLE };
    if (error.status === 403) return { form: ERR.ERR17 };
    return { form: error.status === 0 ? ERR.ERR13 : ERR.ERR19(error.problem.reference ?? 'not available') };
  };

  return (
    <Card title="GitHub repository (beta)" info={PR.ABOUT}>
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
            { onSuccess: () => toast.success(S.S10), onError: (error) => setErrors(failed(error)) },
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
    </Card>
  );
}

function Connected({
  projectId,
  repository: { baseBranch, workflowFound },
  name,
  canManage,
}: {
  projectId: number;
  repository: ProjectRepository;
  name: string;
  canManage: boolean;
}) {
  const [asking, setAsking] = useState(false);
  const [runner, setRunner] = useState(GITHUB_RUNNER);
  const runs = runsOn(runner);
  const disconnect = useDisconnectRepository(projectId);
  const github = `https://github.com/${name}`;
  return (
    <>
      <Card title="GitHub repository (beta)" info={PR.ABOUT}>
        <div className={styles.connected}>
          <p>
            <a href={github} target="_blank" rel="noreferrer">
              {name}
            </a>
            , pull requests go to <code>{baseBranch}</code>
          </p>
          {canManage ? <Button onClick={() => setAsking(true)}>Disconnect</Button> : null}
        </div>
      </Card>
      {workflowFound ? null : (
        <Card title="Add the workflow" info={PR.WORKFLOW_HINT}>
          <ol className={styles.steps}>
            <li>
              Add this file to <code>{baseBranch}</code>.
            </li>
            <li>
              Add the secret <code>ANTHROPIC_API_KEY</code> or <code>CLAUDE_CODE_OAUTH_TOKEN</code>.
            </li>
          </ol>
          <div className={styles.form}>
            <TextField
              label="Runner"
              autoComplete="off"
              hint={PR.RUNNER_HINT}
              value={runner}
              error={runs === null ? V.V22 : undefined}
              onChange={(e) => setRunner(e.target.value)}
            />
          </div>
          <div className={styles.actions}>
            <ButtonLink
              to={`${github}/new/${baseBranch}?filename=${FILE}`}
              target="_blank"
              rel="noreferrer"
              icon="external-link"
            >
              Add file
            </ButtonLink>
            <ButtonLink
              to={`${github}/settings/secrets/actions/new`}
              target="_blank"
              rel="noreferrer"
              icon="external-link"
            >
              Add secret
            </ButtonLink>
          </div>
          <CodeBlock
            label={FILE}
            code={workflow.replace(`runs-on: ${GITHUB_RUNNER}`, `runs-on: ${runs ?? GITHUB_RUNNER}`)}
          />
        </Card>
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
