import { useMutation, useQueryClient } from '@tanstack/react-query';
import {
  api,
  isApiError,
  type StartVerificationRequest,
  type Verification,
  type VerificationOptions,
} from '@/shared/api';
import { ERR } from '@/shared/config/messages';
import { toast } from '@/shared/ui';

/** Starts a test with the values the form SCR-07 proposes: newest copy, first period with requests. */
async function startTest(suggestionId: number): Promise<Verification> {
  const path = `/suggestions/${suggestionId}`;
  const options = await api.get<VerificationOptions>(`${path}/verification-options`);
  const snapshot = options.snapshots[0];
  const workload = options.workloads.find((w) => w.requests > 0);
  if (!snapshot) throw new Error(ERR.ERR05);
  if (!workload) throw new Error(ERR.ERR07);
  const body: StartVerificationRequest = {
    snapshotId: snapshot.id,
    workloadId: workload.id,
    repetitions: options.defaultRepetitions,
  };
  return api.post<Verification>(`${path}/verifications`, body);
}

function reasonOf(error: unknown): string {
  if (!isApiError(error)) return error instanceof Error ? error.message : ERR.ERR13;
  switch (error.code) {
    case 'NETWORK':
      return ERR.ERR13;
    case 'NO_SNAPSHOT':
      return ERR.ERR05;
    case 'NO_WORKLOAD':
      return ERR.ERR07;
    case 'VERIFICATION_RUNNING':
      return ERR.ERR06;
    default:
      return error.problem.reference
        ? ERR.ERR19(error.problem.reference)
        : (error.problem.detail ?? ERR.ERR12(error.code));
  }
}

/** "Test now", and the test that starts by itself for a fix added to the plan (ADR 0107). */
export function useTestFix() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: startTest,
    meta: { handlesErrors: true },
    onError: (error) => toast.error(`The test did not start. ${reasonOf(error)}`),
    onSettled: () =>
      client.invalidateQueries({
        predicate: (q) =>
          ['fix-plan', 'suggestions', 'suggestion', 'verifications', 'problem'].includes(
            String(q.queryKey[0]),
          ),
      }),
  });
}
