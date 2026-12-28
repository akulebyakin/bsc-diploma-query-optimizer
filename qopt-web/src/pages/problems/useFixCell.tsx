import { useCallback } from 'react';
import { useSuggestions } from '@/entities/suggestion';
import type { ProblemSummary } from '@/shared/api';
import { Chip } from '@/shared/ui';

/** "4.6× faster", "2 fixes" or how the problem goes away, for the list. */
export function useFixCell(projectId: number) {
  const suggestions = useSuggestions(projectId).data;
  return useCallback(
    (p: ProblemSummary) => {
      if (p.type === 'CHATTY_REQUEST') return '–';
      const own = (suggestions ?? []).filter((s) => s.problemIds.includes(p.id));
      const best = own
        .filter((s) => s.verdict === 'IMPROVES')
        .sort((a, b) => (b.speedup ?? 0) - (a.speedup ?? 0))[0];
      if (best)
        return <Chip tone="success" icon="circle-check" label={`${best.speedup?.toFixed(1)}× faster`} />;
      if (own.some((s) => s.verdict)) return 'No clear gain';
      return own.length ? 'Not tested' : 'By hand';
    },
    [suggestions],
  );
}
