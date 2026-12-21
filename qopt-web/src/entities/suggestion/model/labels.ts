import type { SuggestionKind, SuggestionStatus, Verdict } from '@/shared/api/types';
import type { ChipTone, IconName } from '@/shared/ui';

/** Glossary names (D21): "Suggestion", never "Recommendation", on screen. */
export const suggestionKinds: Record<SuggestionKind, string> = {
  CREATE_INDEX: 'Add index',
  N_PLUS_ONE_FIX: 'Fix repeated queries',
  QUERY_REWRITE: 'Rewrite query',
  BATCH_WRITE: 'Batch writes',
};

export const suggestionStatuses: Record<SuggestionStatus, { label: string; tone: ChipTone; icon: IconName }> =
  {
    UNVERIFIED: { label: 'Not tested', tone: 'neutral', icon: 'circle' },
    VERIFIED: { label: 'Tested', tone: 'info', icon: 'flask-conical' },
    ACCEPTED: { label: 'Accepted', tone: 'success', icon: 'check' },
    REJECTED: { label: 'Rejected', tone: 'danger', icon: 'x' },
  };

export const verdicts: Record<
  Verdict,
  { label: string; tone: ChipTone; icon: IconName; sentence: string; next: string }
> = {
  IMPROVES: {
    label: 'Improves',
    tone: 'success',
    icon: 'check',
    sentence: 'The change makes the query faster, and the measurements are consistent enough to be sure.',
    next: 'A tech lead can accept it.',
  },
  NEUTRAL: {
    label: 'No meaningful effect',
    tone: 'neutral',
    icon: 'equal',
    sentence: 'The change does not make a noticeable difference: less than 5% faster or slower.',
    next: 'Try another suggestion.',
  },
  DEGRADES: {
    label: 'Makes it worse',
    tone: 'danger',
    icon: 'arrow-up',
    sentence: 'The change makes the query slower. Do not apply it.',
    next: 'Try another suggestion.',
  },
  INCONCLUSIVE: {
    label: 'Inconclusive',
    tone: 'warning',
    icon: 'circle-help',
    sentence: 'The result is not certain enough to decide.',
    next: 'Verify again with more runs.',
  },
};

/** INCONCLUSIVE has two sentences in the spec: high variation of the before runs, or a wide interval. */
export function verdictSentence(verdict: Verdict, baselineCv?: number, cvLimit = 0.1): string {
  if (verdict === 'INCONCLUSIVE' && baselineCv !== undefined && baselineCv > cvLimit) {
    return 'The measurements varied too much to decide.';
  }
  return verdicts[verdict].sentence;
}
