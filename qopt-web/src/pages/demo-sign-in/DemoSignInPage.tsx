import { useEffect } from 'react';
import { useNavigate, useSearchParams } from 'react-router';
import { useRefreshSession } from '@/entities/session';
import { SignInForm, type SignInValues } from '@/features/sign-in';
import { paths } from '@/shared/config/routes';
import { ERR } from '@/shared/config/messages';
import { safeNextPath } from '@/shared/lib/safe-next';
import { demoSignIn } from '@/mocks/identity';
import { InfoTip } from '@/shared/ui';
import styles from './DemoSignInPage.module.css';

/**
 * Demo stand-in for the Keycloak login page (ADR 0019), only in builds on the mock API. A wrong password stays here
 * with ERR-01, as on Keycloak; a deactivated account goes back to SCR-01 with ERR-02, as the platform's refusal does;
 * a correct one opens the mock session, and the guest guard then sends the user to the page asked for.
 */
export function DemoSignInPage() {
  const refresh = useRefreshSession();
  const navigate = useNavigate();
  const [params] = useSearchParams();

  useEffect(() => {
    document.title = 'Demo sign-in - Query Optimizer';
  }, []);

  async function submit(values: SignInValues): Promise<string | null> {
    const result = demoSignIn(values.email, values.password);
    if (result === 'invalid') return ERR.ERR01;
    if (result === 'deactivated') {
      const next = safeNextPath(params.get('next'));
      const query = new URLSearchParams({ error: 'ACCOUNT_DEACTIVATED', ...(next ? { next } : {}) });
      void navigate(`${paths.signIn}?${query.toString()}`, { replace: true });
      return null;
    }
    try {
      await refresh();
      return null;
    } catch {
      return ERR.ERR13;
    }
  }

  return (
    <main className={styles.page}>
      <div className={styles.column}>
        <div className={styles.brand}>
          <span className={styles.mark} aria-hidden="true" />
          <span>Query Optimizer</span>
        </div>
        <div className={styles.titleRow}>
          <h1 className={styles.title}>Demo sign-in</h1>
          <InfoTip label="About this page">
            This page stands in for the company sign-in page (Keycloak), which the demo does not have.
          </InfoTip>
        </div>
        <div className={styles.card}>
          <SignInForm onSubmit={submit} />
        </div>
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
      </div>
    </main>
  );
}
