import { setupWorker } from 'msw/browser';
import { handlers } from './handlers';

/** Mock server in the browser (development and the static demo). */
export const worker = setupWorker(...handlers);
