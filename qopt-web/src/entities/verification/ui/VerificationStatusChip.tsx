import type { VerificationStatus } from '@/shared/api/types';
import { Chip } from '@/shared/ui';
import { verificationStatuses } from '../model/labels';

export function VerificationStatusChip({ status }: { status: VerificationStatus }) {
  const s = verificationStatuses[status];
  return <Chip label={s.label} tone={s.tone} icon={s.icon} />;
}
