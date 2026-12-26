import { useState } from 'react';
import { ERR, S } from '@/shared/config/messages';
import { copyText } from '@/shared/lib/clipboard';
import { IconButton } from './Button';
import { toast } from './toast-store';

/** "Copy" next to a code block: a tick for two seconds and a toast (S-02, ERR-04). */
export function CopyButton({
  text,
  label,
  message = S.S02,
}: {
  text: string;
  label: string;
  message?: string;
}) {
  const [copied, setCopied] = useState(false);
  async function onCopy() {
    if (await copyText(text)) {
      toast.success(message);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } else {
      toast.error(ERR.ERR04);
    }
  }
  return <IconButton icon={copied ? 'check' : 'copy'} label={label} onClick={() => void onCopy()} />;
}
