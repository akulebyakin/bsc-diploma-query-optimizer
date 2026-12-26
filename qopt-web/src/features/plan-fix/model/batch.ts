import { useMutation, useQueryClient, type QueryClient } from '@tanstack/react-query';
import {
  api,
  isApiError,
  type DecisionRequest,
  type PlannedFix,
  type StartVerificationRequest,
  type Suggestion,
  type SuggestionSummary,
  type Verification,
  type VerificationOptions,
} from '@/shared/api';
import { ERR } from '@/shared/config/messages';

/** A fix of the batch that could not be started or accepted, and why. */
export interface FixFailure {
  title: string;
  reason: string;
}

/** Only a fix with a suggestion waits for a test or a decision (ADR 0091). */
function suggestionOf(fix: PlannedFix): SuggestionSummary {
  if (!fix.suggestion) throw new Error('There is no suggestion to test.');
  return fix.suggestion;
}

/** Starts a test with the values the form SCR-07 proposes: newest copy, first period with requests. */
async function startTest(fix: PlannedFix): Promise<void> {
  const path = `/suggestions/${suggestionOf(fix).id}`;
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
  await api.post<Verification>(`${path}/verifications`, body);
}

function accept(fix: PlannedFix): Promise<Suggestion> {
  const body: DecisionRequest = { decision: 'ACCEPT', expectedStatus: suggestionOf(fix).status };
  return api.post<Suggestion>(`/suggestions/${suggestionOf(fix).id}/decision`, body);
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
    case 'DECISION_CONFLICT':
      return 'Its status has changed meanwhile.';
    default:
      return error.problem.reference
        ? ERR.ERR19(error.problem.reference)
        : (error.problem.detail ?? ERR.ERR12(error.code));
  }
}

/** One fix after another: a failure of one does not stop the others. */
async function each(fixes: readonly PlannedFix[], action: (fix: PlannedFix) => Promise<unknown>) {
  const failures: FixFailure[] = [];
  for (const fix of fixes) {
    try {
      await action(fix);
    } catch (error) {
      failures.push({ title: fix.title, reason: reasonOf(error) });
    }
  }
  return failures;
}

function refresh(client: QueryClient) {
  return client.invalidateQueries({
    predicate: (q) =>
      ['fix-plan', 'suggestions', 'suggestion', 'verifications', 'verification-result', 'problem'].includes(
        String(q.queryKey[0]),
      ),
  });
}

function useBatch(action: (fix: PlannedFix) => Promise<unknown>) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (fixes: readonly PlannedFix[]) => each(fixes, action),
    onSettled: () => refresh(client),
  });
}

/** Starts one test per fix; the platform runs them one after another (ADR 0091). */
export const useTestFixes = () => useBatch(startTest);

/** Accepts every fix whose test shows an improvement; one decision per suggestion. */
export const useAcceptFixes = () => useBatch(accept);
