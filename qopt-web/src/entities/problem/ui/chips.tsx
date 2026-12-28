import type { ProblemStatus, ProblemType } from '@/shared/api/types';
import { Chip } from '@/shared/ui';
import { problemStatuses, problemTypes } from '../model/labels';

/** `long`: the full name, as in the catalogue of the types. */
export function ProblemTypeChip({ type, long = false }: { type: ProblemType; long?: boolean }) {
  const t = problemTypes[type];
  return <Chip label={long ? t.long : t.label} tone="neutral" icon={t.icon} />;
}

export function ProblemStatusChip({ status }: { status: ProblemStatus }) {
  const s = problemStatuses[status];
  return <Chip label={s.label} tone={s.tone} icon={s.icon} />;
}
