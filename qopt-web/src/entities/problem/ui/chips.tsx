import type { ProblemStatus, ProblemType } from '@/shared/api/types';
import { Chip } from '@/shared/ui';
import { problemStatuses, problemTypes } from '../model/labels';

export function ProblemTypeChip({ type }: { type: ProblemType }) {
  const t = problemTypes[type];
  return <Chip label={t.label} tone={t.tone} icon={t.icon} />;
}

export function ProblemStatusChip({ status }: { status: ProblemStatus }) {
  const s = problemStatuses[status];
  return <Chip label={s.label} tone={s.tone} icon={s.icon} />;
}
