import type { ReactNode } from 'react';
import { Link } from 'react-router';
import type { ProblemTypeExample, ProblemTypeInfo } from '@/shared/api';
import { cx } from '@/shared/lib/cx';
import { CodeLine, Icon } from '@/shared/ui';
import { TypeIcon } from './TypeIcon';
import { typeLook } from './type-look';
import styles from './ProblemTypesPage.module.css';

interface Props {
  type: ProblemTypeInfo;
  /** Open problems of this type in the current project; the link to them is hidden at 0. */
  open: number;
  problemsHref?: string;
  /** "Ask AI" at the end of the title row. */
  action?: ReactNode;
  /** On a phone the description is a page of its own, so its name is the page title. */
  page?: boolean;
}

/** What a problem type means, when it is found, how it is fixed and how the fix is checked (ADR 0084). */
export function ProblemTypeDescription({ type: t, open, problemsHref, action, page = false }: Props) {
  const Title = page ? 'h1' : 'h2';
  const Heading = page ? 'h2' : 'h3';
  return (
    <article className={cx(styles.description, !page && styles.card)} aria-label={t.name}>
      <div className={styles.titleRow}>
        <TypeIcon type={t.type} large />
        <Title className={styles.title} {...(page ? { tabIndex: -1, 'data-page-title': '' } : {})}>
          {t.name}
        </Title>
        {action ? <span className={styles.action}>{action}</span> : null}
      </div>
      <p className={styles.lead}>{t.description}</p>
      <div className={styles.example}>
        <Heading className={styles.heading}>Example: now and after the fix</Heading>
        <Bars example={t.now} className={styles[typeLook(t.type).tone]} />
        <Bars example={t.afterFix} className={styles.fixed} />
      </div>
      <div className={styles.facts}>
        <div className={styles.fact}>
          <Heading className={styles.heading}>Found when</Heading>
          <p>{t.foundWhen}</p>
        </div>
        <div className={styles.fact}>
          <Heading className={styles.heading}>How the fix is checked</Heading>
          <p>{t.fixCheck}</p>
        </div>
      </div>
      <div className={styles.fact}>
        <Heading className={styles.heading}>Typical fix</Heading>
        <p>{t.fix}</p>
        {t.fixCode ? <CodeLine code={t.fixCode} copyLabel="Copy the typical fix" /> : null}
      </div>
      {open > 0 && problemsHref ? (
        <Link to={problemsHref} className={styles.more}>
          Open in this project: {open}
          <Icon name="chevron-right" />
        </Link>
      ) : null}
    </article>
  );
}

function Bars({ example, className }: { example: ProblemTypeExample; className?: string }) {
  return (
    <div className={cx(styles.barsRow, className)}>
      <span className={styles.barsLabel}>{example.label}</span>
      <span className={styles.bars} aria-hidden="true">
        {example.bars.map((width, i) => (
          <span key={i} style={{ width: `${width / 16}rem` }} />
        ))}
      </span>
    </div>
  );
}
