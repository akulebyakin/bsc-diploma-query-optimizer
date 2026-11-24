import { useState } from 'react';
import type { RegisteredProject } from '@/shared/api';
import { ERR, S } from '@/shared/config/messages';
import { copyText } from '@/shared/lib/clipboard';
import { Banner, Button, CodeBlock, toast } from '@/shared/ui';
import styles from './RegisterProjectDialog.module.css';

/** Key state of SCR-03 (also used after "Create new key" on SCR-04): shown once, with "Copy" and the 4 settings. */
export function AccessKeyPanel({
  registered,
  onCopied,
}: {
  registered: RegisteredProject;
  onCopied: () => void;
}) {
  const [copied, setCopied] = useState(false);
  async function copy() {
    if (await copyText(registered.accessKey)) {
      toast.success(S.S01);
      setCopied(true);
      onCopied();
      window.setTimeout(() => setCopied(false), 2000);
    } else {
      toast.error(ERR.ERR04);
    }
  }
  return (
    <>
      <Banner tone="warning">Copy the access key now. It is shown only once and cannot be recovered.</Banner>
      <div className={styles.keyRow}>
        <label htmlFor="access-key" className={styles.keyLabel}>
          Access key
        </label>
        <div className={styles.keyField}>
          <input
            id="access-key"
            className={styles.keyInput}
            readOnly
            value={registered.accessKey}
            onFocus={(e) => e.target.select()}
          />
          <Button icon={copied ? 'check' : 'copy'} onClick={() => void copy()}>
            {copied ? 'Copied' : 'Copy'}
          </Button>
        </div>
      </div>
      <CodeBlock label="Settings for application.properties" code={registered.settings.join('\n')} />
    </>
  );
}
