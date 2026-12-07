import { Fragment, type ReactNode } from 'react';
import { CodeBlock } from '@/shared/ui';
import { parseMarkdown, type Inline } from '../model/markdown';
import styles from './AnswerText.module.css';

function inline(nodes: Inline[]): ReactNode {
  return nodes.map((n, i) => {
    if (n.kind === 'code') return <code key={i}>{n.text}</code>;
    if (n.kind === 'strong') return <strong key={i}>{inline(n.children)}</strong>;
    if (n.kind === 'em') return <em key={i}>{inline(n.children)}</em>;
    return <Fragment key={i}>{n.text}</Fragment>;
  });
}

/**
 * An answer of the assistant with its Markdown formatted: paragraphs, lists, inline code, emphasis and code blocks
 * with "Copy". Built from React elements only, so HTML inside an answer is shown as text and never interpreted.
 */
export function AnswerText({ text }: { text: string }) {
  return (
    <div className={styles.answerText}>
      {parseMarkdown(text).map((block, i) => {
        if (block.kind === 'code') {
          return (
            <CodeBlock
              key={i}
              code={block.code}
              label={block.language ? block.language.toUpperCase() : 'Code'}
            />
          );
        }
        if (block.kind === 'heading') {
          return (
            <p key={i} className={styles.heading}>
              {inline(block.children)}
            </p>
          );
        }
        if (block.kind === 'list') {
          const items = block.items.map((item, j) => <li key={j}>{inline(item)}</li>);
          return block.ordered ? (
            <ol key={i} start={block.start}>
              {items}
            </ol>
          ) : (
            <ul key={i}>{items}</ul>
          );
        }
        return <p key={i}>{inline(block.children)}</p>;
      })}
    </div>
  );
}
