import { Suspense } from 'react';
import { Link, Outlet, useLocation } from 'react-router';
import { paths } from '@/shared/config/routes';
import { ButtonLink, SkeletonBlock } from '@/shared/ui';
import styles from './GuestShell.module.css';

/** Frame of a page that is open to guests (ADR 0084): the name of the product and "Sign in", no navigation. */
export function GuestShell() {
  const location = useLocation();
  return (
    <div className={styles.shell}>
      <header className={styles.bar}>
        <Link to={paths.signIn} className={styles.brand}>
          <span className={styles.mark} aria-hidden="true" />
          Query Optimizer
        </Link>
        <ButtonLink
          to={`${paths.signIn}?next=${encodeURIComponent(`${location.pathname}${location.search}`)}`}
          variant="primary"
        >
          Sign in
        </ButtonLink>
      </header>
      <main className={styles.main}>
        <Suspense fallback={<SkeletonBlock lines={6} label="Loading the page" />}>
          <Outlet />
        </Suspense>
      </main>
    </div>
  );
}
