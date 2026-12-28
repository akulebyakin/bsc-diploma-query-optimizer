import { useState } from 'react';
import { ERR, S } from '@/shared/config/messages';
import { copyText } from '@/shared/lib/clipboard';
import { IconButton } from './Button';
import styles from './CodeLine.module.css';
import { toast } from './toast-store';

/** Code in a block with "Copy" beside it; long lines wrap instead of scrolling, unlike `CodeBlock`. */
export function CodeLine({ code, copyLabel = 'Copy' }: { code: string; copyLabel?: string }) {
  const [copied, setCopied] = useState(false);
  async function onCopy() {
    if (await copyText(code)) {
      toast.success(S.S02);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } else {
      toast.error(ERR.ERR04);
    }
  }
  return (
    <div className={styles.line}>
      <code>{code}</code>
      <IconButton
        className={styles.copy}
        icon={copied ? 'check' : 'copy'}
        label={copyLabel}
        onClick={() => void onCopy()}
      />
    </div>
  );
}
