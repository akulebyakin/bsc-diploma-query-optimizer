import { Component, type ErrorInfo, type ReactNode } from 'react';
import { ServerErrorPage } from '@/widgets/system-message';
import { logger } from '@/shared/lib/logger';

interface State {
  reference: string | null;
}

/** Last line of defence: a render error anywhere shows ERR-19 with a reference that is also in the log. */
export class ErrorBoundary extends Component<{ children: ReactNode }, State> {
  override state: State = { reference: null };

  static getDerivedStateFromError(): State {
    return {
      reference: Math.random()
        .toString(16)
        .slice(2, 10)
        .toUpperCase()
        .replace(/(.{4})/, '$1-'),
    };
  }

  override componentDidCatch(error: Error, info: ErrorInfo): void {
    logger.error('Render error', {
      reference: this.state.reference,
      message: error.message,
      component: info.componentStack?.split('\n')[1]?.trim(),
    });
  }

  override render() {
    if (this.state.reference) return <ServerErrorPage reference={this.state.reference} />;
    return this.props.children;
  }
}
