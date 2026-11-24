import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import '@/shared/styles/tokens.css';
import '@/shared/styles/global.css';
import { App } from '@/app/App';
import { ErrorBoundary } from '@/app/ErrorBoundary';
import { AppProviders } from '@/app/providers/AppProviders';
import { env } from '@/shared/config/env';
import { logger } from '@/shared/lib/logger';

async function startMockApi(): Promise<void> {
  if (!env.useMockApi) return;
  const { worker } = await import('@/mocks/browser');
  await worker.start({
    serviceWorker: { url: `${env.basePath}mockServiceWorker.js` },
    onUnhandledRequest: 'bypass',
    quiet: true,
  });
  logger.info('Mock API is on: data are PetClinic demo values, not measurements.');
}

window.addEventListener('unhandledrejection', (event) => {
  logger.error('Unhandled promise rejection', { message: String(event.reason) });
});

// If the mock cannot start (for example service workers are blocked), the application still renders and shows
// the connection error (ERR-13) instead of a blank page.
void startMockApi()
  .catch((error: unknown) => logger.error('Mock API did not start', { message: String(error) }))
  .then(() => {
    const root = document.getElementById('root');
    if (!root) throw new Error('Missing #root element');
    createRoot(root).render(
      <StrictMode>
        <ErrorBoundary>
          <AppProviders>
            <App />
          </AppProviders>
        </ErrorBoundary>
      </StrictMode>,
    );
  });
