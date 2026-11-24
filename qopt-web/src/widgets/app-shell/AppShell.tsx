import { Suspense, useEffect, useRef, useState } from 'react';
import { Outlet, useLocation } from 'react-router';
import { rememberProject, useProjectId } from '@/entities/project';
import { AccessDeniedMessage, NotFoundMessage } from '@/widgets/system-message';
import { useConnectionStore } from '@/shared/api';
import { ERR } from '@/shared/config/messages';
import { usePageErrorStore } from '@/shared/lib/page-error-store';
import { Banner, IconButton, SkeletonBlock } from '@/shared/ui';
import styles from './AppShell.module.css';
import { Sidebar } from './Sidebar';

/** Moves focus to the page title after navigation, so screen readers announce the new page (WCAG 2.4.3). */
function useFocusOnNavigate() {
  const location = useLocation();
  const previous = useRef<string | null>(null);
  useEffect(() => {
    const base = (path: string) => path.replace(/\/problems\/\d+$/, '/problems');
    const before = previous.current;
    previous.current = location.pathname;
    // First load, or the detail pane opened or closed on the same list: the pane manages focus itself.
    if (before === null || base(before) === base(location.pathname)) return;
    const timer = window.setTimeout(() => {
      // A dialog opened in the meantime keeps its focus (6.5); the title would hide it from keyboard users.
      if (document.activeElement?.closest('[role="dialog"], dialog')) return;
      const title = document.querySelector<HTMLElement>('main [data-page-title]');
      title?.focus({ preventScroll: false });
    }, 50);
    return () => window.clearTimeout(timer);
  }, [location.pathname]);
}

/** Signed-in layout of every page (5.1): sidebar, connection banner (ERR-13), page or SCR-14. */
export function AppShell() {
  const location = useLocation();
  const projectId = useProjectId();
  const pageError = usePageErrorStore((s) => s.error);
  const clearPageError = usePageErrorStore((s) => s.set);
  const connectionLost = useConnectionStore((s) => s.lost);
  const [menuOpen, setMenuOpen] = useState(false);
  useFocusOnNavigate();

  useEffect(() => {
    clearPageError(null);
    setMenuOpen(false);
  }, [location.pathname, clearPageError]);

  useEffect(() => {
    if (Number.isFinite(projectId)) rememberProject(projectId);
  }, [projectId]);

  return (
    <div className={styles.shell} data-menu-open={menuOpen || undefined}>
      <a className={styles.skip} href="#main">
        Skip to content
      </a>
      <div className={styles.topbar}>
        <IconButton
          icon={menuOpen ? 'x' : 'menu'}
          label={menuOpen ? 'Close menu' : 'Open menu'}
          aria-expanded={menuOpen}
          aria-controls="sidebar"
          onClick={() => setMenuOpen((v) => !v)}
        />
        <span className={styles.topbarBrand}>Query Optimizer</span>
      </div>
      <Sidebar id="sidebar" className={styles.sidebar} />
      <main id="main" className={styles.main} tabIndex={-1}>
        {connectionLost ? <Banner tone="error">{ERR.ERR13}</Banner> : null}
        {pageError === 'not-found' ? (
          <NotFoundMessage />
        ) : pageError === 'access-denied' ? (
          <AccessDeniedMessage />
        ) : (
          <Suspense fallback={<SkeletonBlock lines={6} label="Loading the page" />}>
            <Outlet />
          </Suspense>
        )}
      </main>
    </div>
  );
}
