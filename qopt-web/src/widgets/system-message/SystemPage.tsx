import type { ReactNode } from 'react';
import { env } from '@/shared/config/env';
import { ERR } from '@/shared/config/messages';
import styles from './SystemPage.module.css';

interface SystemPageProps {
  title: string;
  text: string;
  action: ReactNode;
}

/** SCR-14: one message and one way back to Problems. */
export function SystemPage({ title, text, action }: SystemPageProps) {
  return (
    <section className={styles.page} aria-labelledby="system-title">
      <h1 id="system-title" tabIndex={-1} data-page-title>
        {title}
      </h1>
      <p>{text}</p>
      <div>{action}</div>
    </section>
  );
}

export function ServerErrorPage({ reference }: { reference: string }) {
  return (
    <main className={styles.standalone}>
      <SystemPage
        title="Something went wrong"
        text={ERR.ERR19(reference)}
        action={
          <a className={styles.link} href={env.basePath}>
            Back to Problems
          </a>
        }
      />
    </main>
  );
}
