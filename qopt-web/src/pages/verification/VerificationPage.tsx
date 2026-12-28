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

  // The result is named after the fix it is about (ADR 0069); until it is there, after what the page does.
  const name = v?.suggestionTitle ?? 'Verification';
  return (
    <>
      <PageHeader
        title={name}
        breadcrumbs={[
          { label: 'Problems', to: paths.problems(projectId) },
          ...(result.data
            ? [
                {
                  label: result.data.suggestion.problemTitle,
                  to: paths.problem(projectId, result.data.suggestion.problemId),
                },
              ]
            : []),
          { label: done ? 'Test' : name },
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
