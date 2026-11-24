import { ERR } from '@/shared/config/messages';
import { Banner } from './Banner';
import { Button } from './Button';

/** ERR-11 in place of a list: plain reason and "Try again"; filters and input stay (section 7). */
export function InlineError({
  noun,
  onRetry,
  retrying,
}: {
  noun: string;
  onRetry: () => void;
  retrying?: boolean;
}) {
  return (
    <Banner
      tone="error"
      action={
        <Button onClick={onRetry} loading={retrying}>
          Try again
        </Button>
      }
    >
      {ERR.ERR11(noun)}
    </Banner>
  );
}
