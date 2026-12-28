import { isApiError } from '@/shared/api';
import { ERR } from '@/shared/config/messages';

/** Message of a mark that was not saved; the dialog stays open with its text. */
export function errorText(error: unknown): string {
  if (isApiError(error) && error.status === 0) return ERR.ERR13;
  if (isApiError(error) && error.status === 403) return ERR.ERR17;
  return ERR.ERR19(isApiError(error) ? (error.problem.reference ?? 'not available') : 'not available');
}
