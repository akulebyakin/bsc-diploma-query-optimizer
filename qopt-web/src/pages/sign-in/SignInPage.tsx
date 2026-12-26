import { useEffect, useId, useRef, useState, type ReactNode } from 'react';
import { Link, useSearchParams } from 'react-router';
import { useSessionStore } from '@/entities/session';
import { identityGateway, rememberNextPage } from '@/shared/api';
import { ERR, I } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { safeNextPath } from '@/shared/lib/safe-next';
import styles from './SignInPage.module.css';
import { useWanderingGlow } from './useWanderingGlow';

/** Why the platform refused a Keycloak account (`/sign-in?error=<code>`, contract description, ADR 0019). */
function refusalText(error: string | null): string | null {
  if (error === null) return null;
  if (error === 'ACCOUNT_DEACTIVATED') return ERR.ERR02;
  return ERR.ERR19('not available');
}

/** Two SQL fragments drawn in the page colour; only the glow makes them visible. Positions are for 1440 x 900. */
const SQL = [
  {
    text: '-- Seq Scan on visits: 14.2 ms\nCREATE INDEX CONCURRENTLY idx_visits_pet\n    ON visits (pet_id);\nVACUUM (ANALYZE) visits;',
    left: '8.3333%',
    top: '12.2222%',
  },
  {
    text: 'EXPLAIN (ANALYZE, BUFFERS)\nSELECT * FROM visits\n WHERE pet_id = $1;\n-- Index Scan using idx_visits_pet: 3.1 ms',
    left: '61.1111%',
    top: '72.2222%',
  },
];

function SqlText() {
  return SQL.map((b) => (
    <span key={b.left} style={{ left: b.left, top: b.top }}>
      {b.text}
    </span>
  ));
}

const icons: Record<'signed-out' | 'expired' | 'error', ReactNode> = {
  'signed-out': <path d="M3.5 8.5l3 3 6-7" />,
  expired: (
    <>
      <circle cx="8" cy="8" r="6" />
      <path d="M8 5v3l2 1.5" />
    </>
  ),
  error: (
    <>
      <circle cx="8" cy="8" r="6" />
      <path d="M8 5v3.5M8 11h.01" />
    </>
  ),
};

function StatusIcon({ kind }: { kind: keyof typeof icons }) {
  return (
    <svg
      aria-hidden="true"
      width="16"
      height="16"
      viewBox="0 0 16 16"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.6"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      {icons[kind]}
    </svg>
  );
}

/**
 * SCR-01 Sign in (ADR 0059): the product name, at most one status (I-01, I-02 or a refusal such as ERR-02) and one
 * link to the Keycloak login page, where the e-mail and password are entered (ADR 0019). The page asked for (`next`)
 * is kept for the return: the guest guard then sends the user to it, else to the last project's Problems.
 */
export function SignInPage() {
  const notice = useSessionStore((s) => s.notice);
  const [params] = useSearchParams();
  const next = safeNextPath(params.get('next'));
  const refusal = refusalText(params.get('error'));
  const alert = useRef<HTMLParagraphElement>(null);
  const target = identityGateway().signIn;
  const [helpOpen, setHelpOpen] = useState(false);
  const helpId = useId();

  const root = useRef<HTMLElement>(null);
  const orb = useRef<HTMLDivElement>(null);
  const orb2 = useRef<HTMLDivElement>(null);
  const reveal = useRef<HTMLDivElement>(null);
  useWanderingGlow({ root, orb, orb2, reveal });

  useEffect(() => {
    document.title = 'Sign in - Query Optimizer';
  }, []);
  useEffect(() => {
    if (refusal) alert.current?.focus();
  }, [refusal]);

  const arrow = (
    <svg
      aria-hidden="true"
      width="18"
      height="18"
      viewBox="0 0 18 18"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
    >
      <path d="M4 9h10M10 5l4 4-4 4" />
    </svg>
  );

  return (
    <main ref={root} className={styles.page}>
      <div aria-hidden="true" className={styles.sql}>
        <SqlText />
      </div>
      <div ref={reveal} aria-hidden="true" className={`${styles.sql} ${styles.reveal}`}>
        <div className={styles.grid} />
        <SqlText />
      </div>
      <div ref={orb} aria-hidden="true" className={styles.orb} />
      <div ref={orb2} aria-hidden="true" className={styles.orb2} />

      <div className={styles.content}>
        <h1 className={styles.wordmark}>
          <span className={styles.mark} aria-hidden="true">
            <span />
            <span />
          </span>
          Query Optimizer
        </h1>
        <div className={styles.actions}>
          {refusal ? (
            <p ref={alert} role="alert" tabIndex={-1} className={`${styles.status} ${styles.statusError}`}>
              <StatusIcon kind="error" />
              {refusal}
            </p>
          ) : null}
          {!refusal && notice === 'signed-out' ? (
            <p role="status" className={styles.status}>
              <StatusIcon kind="signed-out" />
              {I.I01}
            </p>
          ) : null}
          {!refusal && notice === 'expired' ? (
            <p role="status" className={styles.status}>
              <StatusIcon kind="expired" />
              {I.I02}
            </p>
          ) : null}
          {target.kind === 'external' ? (
            <Link
              to={target.href}
              reloadDocument
              className={styles.cta}
              onClick={() => rememberNextPage(next)}
            >
              Sign in
              {arrow}
            </Link>
          ) : (
            <Link
              to={next ? `${target.to}?next=${encodeURIComponent(next)}` : target.to}
              className={styles.cta}
              onClick={() => rememberNextPage(next)}
            >
              Sign in
              {arrow}
            </Link>
          )}
        </div>
      </div>

      <div className={styles.help}>
        {helpOpen ? (
          <p id={helpId} className={styles.helpNote}>
            You sign in with your company account. Forgot your password? Ask your administrator. A new account
            has a temporary password: copy it without spaces and change it at the first sign-in.
          </p>
        ) : null}
        <span className={styles.helpLinks}>
          <Link to={paths.problemTypes} className={styles.helpButton}>
            What it finds
          </Link>
          <button
            type="button"
            className={styles.helpButton}
            aria-expanded={helpOpen}
            aria-controls={helpOpen ? helpId : undefined}
            onClick={() => setHelpOpen((open) => !open)}
          >
            Help
          </button>
        </span>
      </div>
    </main>
  );
}
