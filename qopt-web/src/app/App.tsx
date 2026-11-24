import { useMemo } from 'react';
import { createBrowserRouter, RouterProvider } from 'react-router';
import { useSessionBootstrap } from '@/entities/session';
import { env } from '@/shared/config/env';
import { routes } from './router/routes';

function SessionGate({ children }: { children: React.ReactNode }) {
  useSessionBootstrap();
  return <>{children}</>;
}

export function App() {
  const router = useMemo(
    () => createBrowserRouter(routes, { basename: env.basePath.replace(/\/$/, '') || '/' }),
    [],
  );
  return (
    <SessionGate>
      <RouterProvider router={router} />
    </SessionGate>
  );
}
