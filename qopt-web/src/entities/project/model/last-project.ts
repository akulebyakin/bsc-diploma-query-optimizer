import { paths } from '@/shared/config/routes';

const KEY = 'qopt.lastProject';

/** Remembers the last opened project so sign-in returns there (SCR-01). Not personal data. */
export function rememberProject(id: number): void {
  try {
    localStorage.setItem(KEY, String(id));
  } catch {
    // storage blocked: the project the platform remembers is used
  }
}

/** Forgets the remembered project when it is the given one (it no longer exists or is not visible). */
export function forgetProject(id: number): void {
  try {
    if (localStorage.getItem(KEY) === String(id)) localStorage.removeItem(KEY);
  } catch {
    // storage blocked: nothing was remembered
  }
}

export function lastProject(): number | null {
  try {
    const value = Number(localStorage.getItem(KEY));
    return Number.isFinite(value) && value > 0 ? value : null;
  } catch {
    return null;
  }
}

/**
 * The project the navigation opens when the address names none: the one opened last in this browser, else the one
 * the platform remembers for the user, else none (an empty platform, or a user without projects yet).
 */
export function homeProject(platformLastProjectId?: number | null): number | null {
  return lastProject() ?? platformLastProjectId ?? null;
}

/** Start page of a signed-in user: the Problems of the home project, or the project list when there is none. */
export function homePath(platformLastProjectId?: number | null): string {
  const id = homeProject(platformLastProjectId);
  return id === null ? paths.projects : paths.problems(id);
}
