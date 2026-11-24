import { useState } from 'react';
import { copyText } from '@/shared/lib/clipboard';
import { cx } from '@/shared/lib/cx';
import { ERR, S } from '@/shared/config/messages';
import { IconButton } from './Button';
import styles from './CodeBlock.module.css';
import { toast } from './toast-store';

interface CodeBlockProps {
  code: string;
  label?: string;
  /** Diff: lines starting with + or - get their sign and colour. */
  diff?: boolean;
  copyLabel?: string;
  /** Text of the success toast; S-02 "Copied." by default. */
  copiedMessage?: string;
}

/** Monospace block with "Copy"; scrolls horizontally, never wraps code (6.5). */
export function CodeBlock({ code, label, diff, copyLabel = 'Copy', copiedMessage = S.S02 }: CodeBlockProps) {
  const [copied, setCopied] = useState(false);
  async function onCopy() {
    if (await copyText(code)) {
      toast.success(copiedMessage);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 2000);
    } else {
      toast.error(ERR.ERR04);
    }
  }
  return (
    <div className={styles.block}>
      <div className={styles.head}>
        {label ? <span className={styles.label}>{label}</span> : <span />}
        <IconButton
          icon={copied ? 'check' : 'copy'}
          label={label ? `${copyLabel} ${label.toLowerCase()}` : copyLabel}
          onClick={() => void onCopy()}
        />
      </div>
      {/* Focusable so keyboard users can scroll long lines (WCAG 2.1.1, axe scrollable-region-focusable). */}
      {/* eslint-disable-next-line jsx-a11y/no-noninteractive-tabindex -- see the line above */}
      <pre className={styles.pre} tabIndex={0} aria-label={label ?? 'Code'}>
        <code>
          {diff
            ? code.split('\n').map((line, i) => (
                <span
                  key={i}
                  className={cx(
                    styles.line,
                    line.startsWith('+') && styles.added,
                    line.startsWith('-') && styles.removed,
                  )}
                >
                  {line}
                  {'\n'}
                </span>
              ))
            : code}
        </code>
      </pre>
    </div>
  );
}
