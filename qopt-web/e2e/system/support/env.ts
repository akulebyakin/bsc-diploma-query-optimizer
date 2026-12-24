/** Settings of the system test, from the environment that scripts/system/system-test.sh sets. */
function required(name: string): string {
  const value = process.env[name];
  if (!value) throw new Error(`${name} is not set; start the system test with scripts/system/system-test.sh`);
  return value;
}

export const systemEnv = {
  /** Origin of the stack's reverse proxy: SPA, API and ingest endpoint (QOPT_PUBLIC_URL of the stack). */
  baseUrl: process.env.QOPT_SYSTEM_URL ?? 'http://localhost:8088',
  /** First administrator created by qopt-api at start-up, with its temporary password. */
  adminEmail: required('QOPT_ADMIN_USER'),
  adminTemporaryPassword: required('QOPT_ADMIN_PASSWORD'),
  /** pg_dump file in the stack's snapshot folder (QOPT_SNAPSHOT_HOST_DIR); empty = no database copy is registered. */
  snapshotFile: process.env.QOPT_SYSTEM_SNAPSHOT ?? '',
} as const;

/** A password that satisfies the realm policy (7 characters, a Latin letter, a symbol, not the user name, not one of the last three). */
export function newPassword(): string {
  const random = Array.from(crypto.getRandomValues(new Uint8Array(12)), (b) =>
    b.toString(16).padStart(2, '0'),
  ).join('');
  return `System-${random}`;
}
