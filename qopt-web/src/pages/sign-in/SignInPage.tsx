import { useEffect } from 'react';
import { useSessionStore } from '@/entities/session';
import { SignInForm } from '@/features/sign-in';
import { env } from '@/shared/config/env';
import { I } from '@/shared/config/messages';
import { Banner } from '@/shared/ui';
import { ProductPreview } from './ProductPreview';
import styles from './SignInPage.module.css';

/** SCR-01 Sign in. After sign-in: the page the user wanted, else the last project's Problems. */
export function SignInPage() {
  const notice = useSessionStore((s) => s.notice);
  useEffect(() => {
    document.title = 'Sign in - Query Optimizer';
  }, []);

  return (
    <main className={styles.page}>
      <div className={styles.column}>
        <div className={styles.brand}>
          <span className={styles.mark} aria-hidden="true" />
          <span>Query Optimizer</span>
        </div>
        <h1 className={styles.title}>Sign in</h1>
        <p className={styles.lead}>Find slow database queries and test fixes before you apply them.</p>
        <div className={styles.card}>
          {notice === 'signed-out' ? <Banner tone="info">{I.I01}</Banner> : null}
          {notice === 'expired' ? <Banner tone="info">{I.I02}</Banner> : null}
          {/* The guest guard sends the signed-in user to the page asked for (next) or to Problems. */}
          <SignInForm onSignedIn={() => undefined} />
          <p className={styles.help}>Forgot your password? Ask your administrator.</p>
        </div>
        {env.useMockApi ? (
          <details className={styles.demo}>
            <summary>Demo accounts</summary>
            <p>
              This demo runs on example data of Spring PetClinic, not on measurements. Every account uses the
              password <code>demo</code>.
            </p>
            <ul>
              <li>
                <code>developer@example.org</code> Developer
              </li>
              <li>
                <code>tech.lead@example.org</code> Tech lead and Developer
              </li>
              <li>
                <code>dba@example.org</code> DBA
              </li>
              <li>
                <code>admin@example.org</code> Administrator
              </li>
            </ul>
          </details>
        ) : null}
      </div>
      <ProductPreview />
    </main>
  );
}
