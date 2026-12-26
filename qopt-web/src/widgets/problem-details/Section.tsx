import { useId, type ReactNode } from 'react';
import { InfoTip } from '@/shared/ui';
import styles from './ProblemDetails.module.css';

/** One block of the panel: a question as its heading, the explanation behind the "i" (ADR 0058, ADR 0081). */
export function Section({
  title,
  info,
  level,
  children,
}: {
  title: string;
  info?: ReactNode;
  level: 2 | 3;
  children: ReactNode;
}) {
  const id = useId();
  const Heading = level === 2 ? 'h2' : 'h3';
  return (
    <section className={styles.section} aria-labelledby={id}>
      <div className={styles.sectionHead}>
        <Heading id={id}>{title}</Heading>
        {info ? <InfoTip className={styles.info}>{info}</InfoTip> : null}
      </div>
      {children}
    </section>
  );
}
