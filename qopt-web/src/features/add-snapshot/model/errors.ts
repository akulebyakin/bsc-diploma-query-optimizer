import { isApiError } from '@/shared/api';
import { ERR, V } from '@/shared/config/messages';

/** Why the platform refused a file, in words for the page. */
export function snapshotError(error: unknown, fileName: string): string {
  if (!isApiError(error)) return ERR.ERR19('not available');
  switch (error.code) {
    case 'SNAPSHOT_EXISTS':
      return ERR.ERR14;
    case 'SNAPSHOT_FORMAT':
      return V.V12;
    case 'SNAPSHOT_NOT_IN_FOLDER':
      return V.V16(fileName);
    case 'SNAPSHOT_VERSION':
      return ERR.ERR15;
    case 'SNAPSHOT_NO_SPACE':
      return ERR.ERR20;
    case 'SNAPSHOT_IN_USE':
      return ERR.ERR21;
    default:
      return error.status === 0 ? ERR.ERR13 : ERR.ERR19(error.problem.reference ?? 'not available');
  }
}
