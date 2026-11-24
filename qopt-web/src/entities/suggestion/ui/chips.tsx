import type { SuggestionStatus, Verdict } from '@/shared/api/types';
import { Chip } from '@/shared/ui';
import { suggestionStatuses, verdicts } from '../model/labels';

export function SuggestionStatusChip({ status }: { status: SuggestionStatus }) {
  const s = suggestionStatuses[status];
  return <Chip label={s.label} tone={s.tone} icon={s.icon} />;
}

export function VerdictChip({ verdict }: { verdict: Verdict }) {
  const v = verdicts[verdict];
  return <Chip label={v.label} tone={v.tone} icon={v.icon} />;
}
