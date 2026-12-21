import { useEffect, useRef } from 'react';
import { useParams } from 'react-router';
import { useProjectId } from '@/entities/project';
import { verdicts } from '@/entities/suggestion';
import { useVerification, useVerificationResult, VerificationStatusChip } from '@/entities/verification';
import { serverErrorReference } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { announce, InlineError, PageHeader, SkeletonBlock } from '@/shared/ui';
import { progressAnnouncement, VerificationProgress } from '@/widgets/verification-progress';
import { VerificationResultView } from '@/widgets/verification-result';

/** The API does not store the chosen workload (always null); the replay uses the recorded requests of the query. */
export const WORKLOAD_FALLBACK = 'recorded requests of the query';

/** SCR-08 while queued or running, SCR-09 when finished; the switch happens in place and is announced. */
export function VerificationPage() {
  const projectId = useProjectId();
  const id = Number(useParams().verificationId);
  const verification = useVerification(id);
  const done = verification.data?.status === 'DONE';
  const result = useVerificationResult(id, done);
  const skeleton = useDelayedFlag(verification.isPending || (done && result.isPending));
  const wasActive = useRef(false);
  const v = verification.data;
  const failed = verification.isError ? verification : result.isError ? result : null;

  // The app's status region (it outlives this page) announces the queue, each step and the verdict.
  const progressText = v ? progressAnnouncement(v) : '';
  useEffect(() => {
    if (v?.status === 'QUEUED' || v?.status === 'RUNNING') wasActive.current = true;
    if (v?.status === 'DONE' && wasActive.current && v.verdict)
      announce(`Verification finished. Verdict: ${verdicts[v.verdict].label}.`);
    else if (progressText) announce(progressText);
  }, [v?.status, v?.verdict, progressText]);
  useEffect(() => () => announce(''), []);

  useEffect(() => {
    document.title = `${done ? 'Verification result' : 'Verification progress'} - Query Optimizer`;
  }, [done]);

  const title = done ? 'Verification result' : 'Verification progress';
  return (
    <>
      <PageHeader
        title={title}
        subtitle={
          done && result.data
            ? `Fix: ${result.data.suggestion.change} · Workload: ${result.data.workload ?? WORKLOAD_FALLBACK} · Database copy: ${result.data.snapshotName}`
            : undefined
        }
        breadcrumbs={[
          { label: 'Verifications', to: paths.verifications(projectId) },
          { label: v?.suggestionTitle ?? 'Verification' },
        ]}
        meta={v && !done ? <VerificationStatusChip status={v.status} /> : null}
      />
      {done && result.data ? (
        <VerificationResultView result={result.data} projectId={projectId} />
      ) : v && !done ? (
        <VerificationProgress verification={v} projectId={projectId} />
      ) : failed ? (
        <InlineError
          noun={failed === verification ? 'verification' : 'verification result'}
          reference={serverErrorReference(failed.error)}
          onRetry={() => void failed.refetch()}
          retrying={failed.isFetching}
        />
      ) : skeleton ? (
        <SkeletonBlock lines={8} label="Loading the verification" />
      ) : null}
    </>
  );
}
