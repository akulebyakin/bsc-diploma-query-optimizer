import { render, screen } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { logger, type LogEntry } from '@/shared/lib/logger';
import { ErrorBoundary } from './ErrorBoundary';
import { RouteError } from './router/RouteError';

function Broken(): never {
  throw new Error('render failed');
}

const REFERENCE = /reference: ([0-9A-F]{4}-[0-9A-F]{1,4})\./;

describe('ErrorBoundary and RouteError (ERR-19, last line of defence)', () => {
  let entries: LogEntry[];
  let unsubscribe: () => void;
  beforeEach(() => {
    entries = [];
    unsubscribe = logger.subscribe((e) => entries.push(e));
    // React and the logger report the thrown error on the console; keep the test output readable.
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
  });
  afterEach(() => {
    unsubscribe();
    vi.restoreAllMocks();
  });

  it('renders the children while nothing fails', () => {
    render(
      <ErrorBoundary>
        <p>Page</p>
      </ErrorBoundary>,
    );
    expect(screen.getByText('Page')).toBeInTheDocument();
  });

  it('shows ERR-19 with a reference and logs the same reference', () => {
    render(
      <ErrorBoundary>
        <Broken />
      </ErrorBoundary>,
    );
    expect(screen.getByRole('heading', { level: 1, name: 'Something went wrong' })).toBeInTheDocument();
    const text = screen.getByText(/Something went wrong on our side/).textContent;
    const reference = REFERENCE.exec(text)?.[1];
    expect(reference).toBeDefined();
    const logged = entries.find((e) => e.message === 'Render error');
    expect(logged?.level).toBe('error');
    expect(logged?.context).toMatchObject({ reference, message: 'render failed' });
    expect(screen.getByRole('link', { name: 'Back to Problems' })).toHaveAttribute('href', '/');
  });

  it('shows ERR-19 for a route that fails to render and logs it once', () => {
    const router = createMemoryRouter([{ path: '/', element: <Broken />, errorElement: <RouteError /> }]);
    render(<RouterProvider router={router} />);
    const text = screen.getByText(/Something went wrong on our side/).textContent;
    const reference = REFERENCE.exec(text)?.[1];
    const logged = entries.filter((e) => e.message === 'Route error');
    expect(logged).toHaveLength(1);
    expect(logged[0]?.context).toMatchObject({ reference, message: 'render failed' });
  });

  it('logs a non-Error value thrown by a route as text', () => {
    const router = createMemoryRouter([
      {
        path: '/',
        loader: () => {
          // A failed dynamic import can reject with a value that is not an Error.
          // eslint-disable-next-line @typescript-eslint/only-throw-error -- that case is what is tested
          throw 'chunk failed';
        },
        element: <p>never</p>,
        errorElement: <RouteError />,
      },
    ]);
    render(<RouterProvider router={router} />);
    return vi.waitFor(() =>
      expect(entries.find((e) => e.message === 'Route error')?.context).toMatchObject({
        message: 'chunk failed',
      }),
    );
  });
});
