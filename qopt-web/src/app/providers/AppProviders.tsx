import { QueryClientProvider, type QueryClient } from '@tanstack/react-query';
import { useEffect, useState, type ReactNode } from 'react';
import { applyTheme, useThemeStore } from '@/features/switch-theme';
import { Toaster } from '@/shared/ui';
import { createQueryClient } from './query-client';

function ThemeEffect() {
  const choice = useThemeStore((s) => s.choice);
  useEffect(() => applyTheme(choice), [choice]);
  return null;
}

export function AppProviders({ children, client }: { children: ReactNode; client?: QueryClient }) {
  const [queryClient] = useState(() => client ?? createQueryClient());
  return (
    <QueryClientProvider client={queryClient}>
      <ThemeEffect />
      {children}
      <Toaster />
    </QueryClientProvider>
  );
}
