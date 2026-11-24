/**
 * The only place that writes to the console (ESLint forbids console elsewhere). Errors carry a short context so a
 * report from a user can be matched; no personal data or request bodies are logged.
 */
type Level = 'debug' | 'info' | 'warn' | 'error';

export interface LogEntry {
  level: Level;
  message: string;
  context?: Record<string, unknown>;
  time: string;
}

const listeners = new Set<(entry: LogEntry) => void>();

function write(level: Level, message: string, context?: Record<string, unknown>): void {
  const entry: LogEntry = { level, message, time: new Date().toISOString(), ...(context ? { context } : {}) };
  listeners.forEach((listener) => listener(entry));
  if (level === 'debug' && !import.meta.env.DEV) return;
  const args = context ? [`[qopt] ${message}`, context] : [`[qopt] ${message}`];
  console[level](...args);
}

export const logger = {
  debug: (message: string, context?: Record<string, unknown>) => write('debug', message, context),
  info: (message: string, context?: Record<string, unknown>) => write('info', message, context),
  warn: (message: string, context?: Record<string, unknown>) => write('warn', message, context),
  error: (message: string, context?: Record<string, unknown>) => write('error', message, context),
  /** For tests and a future remote sink. */
  subscribe(listener: (entry: LogEntry) => void): () => void {
    listeners.add(listener);
    return () => listeners.delete(listener);
  },
};
