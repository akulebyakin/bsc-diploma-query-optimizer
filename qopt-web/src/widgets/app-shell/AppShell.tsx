import { Suspense, useCallback, useEffect, useRef, useState } from 'react';
import { Outlet, useLocation } from 'react-router';
import { forgetProject, rememberProject, useProject, useProjectId } from '@/entities/project';
import { AccessDeniedMessage, NotFoundMessage } from '@/widgets/system-message';
import { ProductTour } from '@/features/product-tour';
import { isApiError, useConnectionStore } from '@/shared/api';
import { ERR, I } from '@/shared/config/messages';
import { useDevice } from '@/shared/lib/device';
import { startKeyboardWatch } from '@/shared/lib/keyboard';
import { usePageErrorStore } from '@/shared/lib/page-error-store';
import { Banner, SkeletonBlock } from '@/shared/ui';
import { useReconnect } from './useReconnect';
import styles from './AppShell.module.css';
import { BottomTabBar } from './BottomTabBar';
import { Sidebar } from './Sidebar';
import { TopBar } from './TopBar';

/** Moves focus to the page title after navigation, so screen readers announce the new page (WCAG 2.4.3). */
function useFocusOnNavigate() {
  const location = useLocation();
  const previous = useRef<string | null>(null);
  useEffect(() => {
    const base = (path: string) =>
      path.replace(/\/problems\/\d+$/, '/problems').replace(/^\/problem-types\/.+$/, '/problem-types');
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

/** Rail of the tablet class: collapsed by default; the choice is kept on this device. */
function useRailExpanded(): [boolean, () => void] {
  const [expanded, setExpanded] = useState(() => {
    try {
      return localStorage.getItem('qopt.rail') === 'expanded';
    } catch {
      return false;
    }
  });
  const toggle = useCallback(() => {
    setExpanded((value) => {
      try {
        localStorage.setItem('qopt.rail', value ? 'collapsed' : 'expanded');
      } catch {
        // Storage blocked: the rail still works for this visit.
      }
      return !value;
    });
  }, []);
  return [expanded, toggle];
}

/**
 * Signed-in layout of every page (5.1, ADR 0014): the navigation follows the device class from useDevice -
 * icon row on a watch, top bar and bottom tab bar on a phone, side rail on a tablet, sidebar on a desktop - then
 * the connection banner (ERR-13) and the page or SCR-14. The layout is rebuilt when the window changes class.
 */
export function AppShell() {
  const location = useLocation();
  const projectId = useProjectId();
  const pageError = usePageErrorStore((s) => s.error);
  const clearPageError = usePageErrorStore((s) => s.set);
  const connectionLost = useConnectionStore((s) => s.lost);
  const device = useDevice();
  const [railExpanded, toggleRail] = useRailExpanded();
  useFocusOnNavigate();
  const updating = useReconnect();

  useEffect(() => {
    clearPageError(null);
  }, [location.pathname, clearPageError]);

  // Only a project the platform returns is remembered; one it no longer knows (404) is forgotten, so sign-in does
  // not keep returning to "Page not found".
  const project = useProject(projectId);
  const projectMissing = isApiError(project.error) && project.error.status === 404;
  useEffect(() => {
    if (project.data) rememberProject(project.data.id);
    else if (projectMissing) forgetProject(projectId);
  }, [project.data, projectMissing, projectId]);

  useEffect(() => startKeyboardWatch(), []);

  const nav = device.navigation;
  const railCollapsed = nav === 'rail' && !railExpanded;
  return (
    <div
      className={styles.shell}
      data-navigation={nav}
      data-rail={nav === 'rail' ? (railCollapsed ? 'collapsed' : 'expanded') : undefined}
      data-width={device.widthClass}
      data-panes={device.panes}
    >
      <div className={styles.glow} aria-hidden="true" />
      <a className={styles.skip} href="#main">
        Skip to content
      </a>
      {nav === 'sidebar' || nav === 'rail' ? (
        <Sidebar
          id="sidebar"
          className={styles.sidebar}
          collapsed={railCollapsed}
          onToggle={nav === 'rail' ? toggleRail : undefined}
        />
      ) : (
        <TopBar iconRow={nav === 'icon-row'} />
      )}
      {nav === 'tab-bar' ? <BottomTabBar /> : null}
      <main id="main" className={styles.main} tabIndex={-1}>
        {device.widthClass === 'watch' ? <Banner tone="info">{I.I11}</Banner> : null}
        {updating ? (
          <Banner tone="info">{I.I26}</Banner>
        ) : connectionLost ? (
          <Banner tone="error">{ERR.ERR13}</Banner>
        ) : null}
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
      <ProductTour autoStart={device.widthClass !== 'watch'} />
    </div>
  );
}
