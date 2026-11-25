import { useEffect, useRef } from 'react';
import { useSearchParams } from 'react-router';
import { useSessionStore } from '@/entities/session';
import { identityGateway, rememberNextPage } from '@/shared/api';
import { ERR, I } from '@/shared/config/messages';
import { safeNextPath } from '@/shared/lib/safe-next';
import { Banner, ButtonLink } from '@/shared/ui';
import { ProductPreview } from './ProductPreview';
import styles from './SignInPage.module.css';

/** Why the platform refused a Keycloak account (`/sign-in?error=<code>`, contract description, ADR 0019). */
function refusalText(error: string | null): string | null {
  if (error === null) return null;
  if (error === 'ACCOUNT_DEACTIVATED') return ERR.ERR02;
  return ERR.ERR19('not available');
}

/**
 * SCR-01 Sign in. The e-mail and password are entered on the Keycloak login page (ADR 0019); this page explains the
 * product, shows I-01, I-02 or a refusal (ERR-02) and leads there. The page asked for (`next`) is kept for the
 * return: the guest guard then sends the user to it, else to the last project's Problems.
 */
export function SignInPage() {
  const notice = useSessionStore((s) => s.notice);
  const [params] = useSearchParams();
  const next = safeNextPath(params.get('next'));
  const refusal = refusalText(params.get('error'));
  const banner = useRef<HTMLDivElement>(null);
  const target = identityGateway().signIn;

  useEffect(() => {
    document.title = 'Sign in - Query Optimizer';
  }, []);
  useEffect(() => {
    if (refusal) banner.current?.focus();
  }, [refusal]);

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
          {refusal ? (
            <Banner ref={banner} tone="error">
              {refusal}
            </Banner>
          ) : null}
          {!refusal && notice === 'signed-out' ? <Banner tone="info">{I.I01}</Banner> : null}
          {!refusal && notice === 'expired' ? <Banner tone="info">{I.I02}</Banner> : null}
          <p className={styles.help}>You sign in with your company account on the next page.</p>
          {target.kind === 'external' ? (
            <ButtonLink
              to={target.href}
              reloadDocument
              variant="primary"
              size="large"
              block
              onClick={() => rememberNextPage(next)}
            >
              Continue to sign in
            </ButtonLink>
          ) : (
            <ButtonLink
              to={next ? `${target.to}?next=${encodeURIComponent(next)}` : target.to}
              variant="primary"
              size="large"
              block
              onClick={() => rememberNextPage(next)}
            >
              Continue to sign in
            </ButtonLink>
          )}
          <p className={styles.help}>Forgot your password? Ask your administrator.</p>
        </div>
      </div>
      <ProductPreview />
    </main>
  );
}
