import { useState } from 'react';
import { ERR, S } from '@/shared/config/messages';
import { copyText } from '@/shared/lib/clipboard';
import { announce, Button, toast } from '@/shared/ui';
import styles from './AddSnapshot.module.css';

/** "Copy", which turns into "Copied" for a moment. */
export function CopyLink({ text, label }: { text: string; label: string }) {
  const [copied, setCopied] = useState(false);
  async function onCopy() {
    if (await copyText(text)) {
      announce(S.S02);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } else {
      toast.error(ERR.ERR04);
    }
  }
  return (
    <Button
      variant="ghost"
      size="large"
      className={styles.copy}
      aria-label={label}
      onClick={() => void onCopy()}
    >
      {copied ? 'Copied' : 'Copy'}
    </Button>
  );
}
