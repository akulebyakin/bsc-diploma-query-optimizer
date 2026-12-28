import { expect, type Page } from '@playwright/test';
import { SignInPage, type Account } from '../pages';

/** Key screens of SC1-SC3 (ADR 0014, Figma page 08) checked on every device. */
export interface Screen {
  id: string;
  name: string;
  account: Account;
  path: string;
  /** Visible heading that tells the page has loaded. */
  ready: string;
  /** Opens a dialog or state after loading (e.g. the decision dialog). */
  open?: string;
}

export const screens: Screen[] = [
  {
    id: 'scr-05',
    name: 'SCR-05 Problems',
    account: 'developer',
    path: '/projects/1/problems',
    ready: 'Problems',
  },
  {
    id: 'scr-05-fixed',
    name: 'SCR-05 Problems, Fixed',
    account: 'techLead',
    path: '/projects/1/problems?status=NOT_DETECTED',
    ready: 'Problems',
  },
  {
    id: 'scr-05-rejected',
    name: 'SCR-05 Problems, Rejected',
    account: 'techLead',
    path: '/projects/1/problems?status=WONT_FIX',
    ready: 'Problems',
  },
  {
    id: 'scr-06',
    name: 'SCR-06 Problem details',
    account: 'developer',
    path: '/projects/1/problems/101',
    ready: 'The same query runs 14 times in one request',
  },
  {
    id: 'scr-07',
    name: 'SCR-07 Verify suggestion',
    account: 'developer',
    path: '/projects/1/suggestions/201/verify',
    ready: 'Verify suggestion',
  },
  {
    id: 'scr-09',
    name: 'SCR-09 Verification result',
    account: 'techLead',
    path: '/projects/1/verifications/301',
    ready: 'Load visits in batches',
  },
  {
    id: 'scr-09-decision',
    name: 'SCR-09 Decision (Reject dialog)',
    account: 'techLead',
    path: '/projects/1/verifications/301',
    ready: 'Load visits in batches',
    open: 'Reject',
  },
  {
    id: 'scr-04',
    name: 'SCR-04 Connection',
    account: 'admin',
    path: '/projects/1/settings/connection',
    ready: 'Project settings',
  },
  {
    id: 'scr-12',
    name: 'SCR-12 Database copies',
    account: 'dba',
    path: '/projects/2/settings/database-copies',
    ready: 'Drop a database copy here',
  },
  {
    id: 'scr-12-list',
    name: 'SCR-12 Database copies, list',
    account: 'dba',
    path: '/projects/1/settings/database-copies',
    ready: 'Project settings',
  },
  {
    id: 'scr-15',
    name: 'SCR-15 Live',
    account: 'developer',
    path: '/projects/1/live',
    ready: 'Live',
  },
  {
    id: 'scr-18',
    name: 'SCR-18 Problem types',
    account: 'developer',
    path: '/problem-types/N_PLUS_ONE',
    ready: 'Repeated queries (N+1)',
  },
  {
    id: 'scr-19',
    name: 'SCR-19 Fix plan, empty',
    account: 'developer',
    path: '/projects/1/fix-plan',
    ready: 'Fix plan',
  },
  {
    id: 'scr-20',
    name: 'SCR-20 GitHub',
    account: 'admin',
    path: '/projects/1/settings/repository',
    ready: 'GitHub repository (beta)',
  },
  {
    id: 'scr-21',
    name: 'SCR-21 Versions',
    account: 'developer',
    path: '/projects/1/versions',
    ready: 'Versions',
  },
  {
    id: 'scr-16',
    name: 'SCR-16 Display settings',
    account: 'developer',
    path: '/settings/display',
    ready: 'Display settings',
  },
];

/** Signs in and opens a key screen, ready for checks. */
export async function openScreen(page: Page, screen: Screen): Promise<void> {
  await SignInPage.as(page, screen.account, screen.path);
  await expect(page.getByRole('heading', { name: screen.ready }).first()).toBeVisible();
  if (screen.open) {
    await page.getByRole('button', { name: screen.open, exact: true }).click();
    await expect(page.getByRole('dialog')).toBeVisible();
  }
  // Data, lazy chunks, charts and fonts settle before measuring (a busy CI machine is slower).
  await page.waitForLoadState('networkidle');
  await page.evaluate(() => document.fonts.ready);
  await page.evaluate(() => new Promise((r) => requestAnimationFrame(() => requestAnimationFrame(r))));
}
