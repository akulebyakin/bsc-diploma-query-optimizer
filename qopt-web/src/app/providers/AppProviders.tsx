import { QueryClientProvider, type QueryClient } from '@tanstack/react-query';
import { useEffect, useState, type ReactNode } from 'react';
import { applyDisplay, useDisplayStore } from '@/shared/lib/display';
import { Announcer, Toaster } from '@/shared/ui';
import { createQueryClient } from './query-client';

/** Applies SCR-16 Display settings (theme, text size, density, motion) at once, without a reload. */
function DisplayEffect() {
  const scale = useDisplayStore((s) => s.scale);
  const theme = useDisplayStore((s) => s.theme);
  const density = useDisplayStore((s) => s.density);
  const motion = useDisplayStore((s) => s.motion);
  useEffect(() => applyDisplay({ scale, theme, density, motion }), [scale, theme, density, motion]);
  return null;
}

export function AppProviders({ children, client }: { children: ReactNode; client?: QueryClient }) {
  const [queryClient] = useState(() => client ?? createQueryClient());
  return (
    <QueryClientProvider client={queryClient}>
      <DisplayEffect />
      {children}
      <Toaster />
      <Announcer />
    </QueryClientProvider>
  );
}
