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
  /** Colours SQL keywords, parameters and Java annotations (ADR 0061); the text stays the same. */
  highlight?: boolean;
  /** The label names the block for assistive technology only (the refreshed query card, ADR 0061). */
  hideLabel?: boolean;
  className?: string;
}

const SQL_WORDS = new Set(
  (
    'select from where and or not in is null join left right inner outer on as order by group having limit offset ' +
    'insert into values update set delete distinct count exists like between union all case when then else end fetch'
  ).split(' '),
);
const TOKENS = /(\b[a-z_]+\b|\?|\$\d+|@\w+(?:\([^)]*\))?)/gi;

/** SQL keywords, bind parameters and annotations as spans; everything else as plain text. */
function highlighted(code: string) {
  return code.split(TOKENS).map((part, i) => {
    if (i % 2 === 0) return part;
    if (part === '?' || part.startsWith('$'))
      return (
        <span key={i} className={styles.param}>
          {part}
        </span>
      );
    if (part.startsWith('@'))
      return (
        <span key={i} className={styles.annotation}>
          {part}
        </span>
      );
    return SQL_WORDS.has(part.toLowerCase()) ? (
      <span key={i} className={styles.keyword}>
        {part}
      </span>
    ) : (
      part
    );
  });
}

/** Monospace block with "Copy"; scrolls horizontally, never wraps code (6.5). */
export function CodeBlock({
  code,
  label,
  diff,
  copyLabel = 'Copy',
  copiedMessage = S.S02,
  highlight = false,
  hideLabel = false,
  className,
}: CodeBlockProps) {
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
    <div className={cx(styles.block, hideLabel && styles.bare, className)}>
      <div className={styles.head}>
        {label && !hideLabel ? <span className={styles.label}>{label}</span> : <span />}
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
            : highlight
              ? highlighted(code)
              : code}
        </code>
      </pre>
    </div>
  );
}
