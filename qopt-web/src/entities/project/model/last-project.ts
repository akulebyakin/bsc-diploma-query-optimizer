const KEY = 'qopt.lastProject';

/** Remembers the last opened project so sign-in returns there (SCR-01). Not personal data. */
export function rememberProject(id: number): void {
  try {
    localStorage.setItem(KEY, String(id));
  } catch {
    // storage blocked: the default project is used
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
