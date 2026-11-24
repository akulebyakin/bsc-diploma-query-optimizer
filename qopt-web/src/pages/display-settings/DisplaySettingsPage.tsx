import { useEffect } from 'react';
import { DisplaySettingsForm } from '@/features/display-settings';
import { PageHeader } from '@/shared/ui';

/** SCR-15 Display settings (ADR 0014), reached from the account menu. */
export function DisplaySettingsPage() {
  useEffect(() => {
    document.title = 'Display settings - Query Optimizer';
  }, []);
  return (
    <>
      <PageHeader title="Display settings" subtitle="How Query Optimizer looks on this device." />
      <DisplaySettingsForm />
    </>
  );
}
