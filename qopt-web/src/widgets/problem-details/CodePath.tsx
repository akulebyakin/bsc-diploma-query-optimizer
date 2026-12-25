import type { CSSProperties } from 'react';
import { cx } from '@/shared/lib/cx';
import { CopyButton } from '@/shared/ui';
import styles from './ProblemDetails.module.css';

/** The path from the endpoint to the query: a tree where there is room, steps of class and method on a phone. */
export function CodePath({ frames }: { frames: string[] }) {
  const text = frames.map((frame, i) => `${i === 0 ? '' : `${'  '.repeat(i - 1)}└ `}${frame}`).join('\n');
  return (
    <div className={styles.path}>
      {/* Focusable so keyboard users can scroll long lines (WCAG 2.1.1, axe scrollable-region-focusable). */}
      {/* eslint-disable-next-line jsx-a11y/no-noninteractive-tabindex -- see the line above */}
      <ol className={styles.frames} tabIndex={0} aria-label="Place in code">
        {frames.map((frame, i) => {
          // "Class.method()" splits at the dot, a mapping "Class.field @Annotation" before the annotation.
          const mapping = frame.includes(' @');
          const cut = frame.indexOf(mapping ? ' @' : '.');
          return (
            <li
              key={i}
              className={cx(mapping && styles.mapping)}
              style={{ '--depth': Math.max(0, i - 1) } as CSSProperties}
            >
              {cut > 0 ? (
                <>
                  <span className={styles.frameClass}>{frame.slice(0, cut)}</span>
                  <span className={styles.frameDot}>{mapping ? ' ' : '.'}</span>
                  <span className={styles.frameMethod}>{frame.slice(cut + 1)}</span>
                </>
              ) : (
                frame
              )}
            </li>
          );
        })}
      </ol>
      <CopyButton text={text} label="Copy place in code" />
    </div>
  );
}
