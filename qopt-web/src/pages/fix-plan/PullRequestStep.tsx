import { useCreatePullRequest } from '@/entities/fix-plan';
import { useProject } from '@/entities/project';
import type { PullRequest } from '@/shared/api';
import { PR } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { Banner, Button, ButtonLink, Icon } from '@/shared/ui';
import { fixCount } from './model';
import { Step } from './Step';
import styles from './FixPlanPage.module.css';

const CHECKS = {
  NONE: null,
  RUNNING: { icon: 'loader-circle', text: 'Checks are running' },
  PASSED: { icon: 'circle-check', text: 'Checks passed' },
  FAILED: { icon: 'circle-x', text: 'Checks failed' },
} as const;

function OpenInGitHub({ url, variant }: { url: string | null | undefined; variant?: 'primary' }) {
  return url ? (
    <ButtonLink
      to={url}
      target="_blank"
      rel="noreferrer"
      icon="external-link"
      {...(variant ? { variant } : {})}
    >
      Open in GitHub
    </ButtonLink>
  ) : null;
}

/** The change that Claude Code makes in GitHub Actions, then its pull request (ADR 0092). */
export function PullRequestStep({ pullRequest }: { pullRequest: PullRequest }) {
  const { status, number, url, fixIds } = pullRequest;
  const fixes = fixCount(fixIds.length);
  if (status === 'RUNNING')
    return (
      <Step title={`Claude Code changes the code for ${fixes}`} info={PR.RUNNING_HINT}>
        <p className={styles.live}>
          <Icon name="loader-circle" />
          <span>Usually takes several minutes.</span>
          {url ? (
            <a href={url} target="_blank" rel="noreferrer">
              Open in GitHub
            </a>
          ) : null}
        </p>
      </Step>
    );
  const checks = CHECKS[pullRequest.checks];
  return (
    <Step
      title={`Pull request #${number} with ${fixes}`}
      info={PR.OPEN_HINT}
      action={<OpenInGitHub url={url} variant="primary" />}
    >
      <p className={styles.live}>
        {checks ? <Icon name={checks.icon} /> : null}
        <span>
          {checks ? `${checks.text}. ` : null}
          {pullRequest.checks === 'FAILED' ? 'See why in GitHub.' : 'Review and merge it in GitHub.'}
        </span>
      </p>
    </Step>
  );
}

/** Why the last attempt gave no merged pull request. */
export function PullRequestProblem({
  projectId,
  pullRequest: { status, failure, number, url },
}: {
  projectId: number;
  pullRequest: PullRequest;
}) {
  const canManage = useProject(projectId).data?.canManage;
  if (status === 'CLOSED')
    return (
      <Banner tone="info" action={<OpenInGitHub url={url} />}>
        {PR.CLOSED(number)}
      </Banner>
    );
  const settings = failure === 'NO_ACCESS' || failure === 'WORKFLOW_MISSING';
  return (
    <Banner
      tone="error"
      action={
        settings && canManage ? (
          <ButtonLink to={paths.repository(projectId)}>Open settings</ButtonLink>
        ) : settings ? null : (
          <OpenInGitHub url={url} />
        )
      }
    >
      {PR.FAILURE[failure ?? 'GITHUB_UNAVAILABLE']}
    </Banner>
  );
}

/** The button of the third way to change the code; leads to the settings until a repository is connected. */
export function CreatePullRequest({
  projectId,
  fixIds,
  repository,
  busy,
}: {
  projectId: number;
  fixIds: number[];
  repository: string | null;
  busy: boolean;
}) {
  const create = useCreatePullRequest(projectId);
  const canManage = useProject(projectId).data?.canManage;
  if (!repository)
    return canManage ? (
      <ButtonLink to={paths.repository(projectId)} variant="primary">
        Connect GitHub
      </ButtonLink>
    ) : null;
  return (
    <Button
      variant="primary"
      loading={create.isPending}
      disabled={busy}
      aria-describedby="about-pull-request"
      onClick={() => create.mutate(fixIds)}
    >
      Create pull request
    </Button>
  );
}

export function AboutPullRequest({
  projectId,
  repository,
  busy,
}: {
  projectId: number;
  repository: string | null;
  busy: boolean;
}) {
  const canManage = useProject(projectId).data?.canManage;
  return (
    <p id="about-pull-request" className={styles.note}>
      {busy ? (
        PR.ONE_AT_A_TIME
      ) : repository ? (
        <>
          Claude Code changes the code in <code>{repository}</code> on a new branch.
        </>
      ) : canManage ? (
        PR.NOT_CONNECTED
      ) : (
        PR.ASK_OWNER
      )}
    </p>
  );
}
