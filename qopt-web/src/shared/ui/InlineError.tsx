import { useConnectionStore } from '@/shared/api/connection-store';
import { ERR } from '@/shared/config/messages';
import { Banner } from './Banner';
import { Button } from './Button';
import { SkeletonBlock } from './Layout';

/**
 * ERR-11 in place of a list or detail: plain reason and "Try again"; filters and input stay (section 7). With the
 * reference of a server error it shows ERR-19 instead, so the user can quote the reference to an administrator.
 */
export function InlineError({
  noun,
  onRetry,
  retrying,
  reference,
}: {
  noun: string;
  onRetry: () => void;
  retrying?: boolean;
  reference?: string;
}) {
  const waiting = useConnectionStore((s) => s.updating);
  // The banner on top says why; this place fills by itself.
  if (waiting) return <SkeletonBlock lines={4} label="Waiting for the update of the site" />;
  return (
    <Banner
      tone="error"
      action={
        <Button onClick={onRetry} loading={retrying}>
          Try again
        </Button>
      }
    >
      {reference ? ERR.ERR19(reference) : ERR.ERR11(noun)}
    </Banner>
  );
}
