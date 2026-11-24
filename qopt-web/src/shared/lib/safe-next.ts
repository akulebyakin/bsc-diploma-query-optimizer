/**
 * Only same-application paths are allowed as the return address after sign-in, so a crafted link cannot send the
 * user to another site (open redirect).
 */
export function safeNextPath(next: string | null | undefined): string | null {
  if (!next) return null;
  if (!next.startsWith('/') || next.startsWith('//') || next.startsWith('/\\') || next.includes('://'))
    return null;
  return next;
}
