import { useCallback, useEffect, useState } from 'react';
import type { ProblemType, ProblemTypeInfo } from '@/shared/api';

const KEY = 'qopt.problem-types.known';

function readKnown(): string[] | null {
  try {
    const value: unknown = JSON.parse(localStorage.getItem(KEY) ?? 'null');
    return Array.isArray(value) ? value.filter((v): v is string => typeof v === 'string') : null;
  } catch {
    return null;
  }
}

function writeKnown(types: string[]) {
  try {
    localStorage.setItem(KEY, JSON.stringify(types));
  } catch {
    // Storage blocked: nothing is marked as new, the page works the same.
  }
}

/**
 * Checks this browser has not shown yet (ADR 0084). On the first visit nothing is new. A new type keeps its mark for
 * the rest of the visit in which it was opened.
 */
export function useNewTypes(types: ProblemTypeInfo[] | undefined) {
  const [fresh, setFresh] = useState<ReadonlySet<ProblemType>>(new Set());
  useEffect(() => {
    if (!types) return;
    const known = readKnown();
    if (known) setFresh(new Set(types.map((t) => t.type).filter((t) => !known.includes(t))));
    else writeKnown(types.map((t) => t.type));
  }, [types]);
  const markSeen = useCallback((type: ProblemType) => {
    const known = readKnown();
    if (known && !known.includes(type)) writeKnown([...known, type]);
  }, []);
  return { fresh, markSeen };
}
