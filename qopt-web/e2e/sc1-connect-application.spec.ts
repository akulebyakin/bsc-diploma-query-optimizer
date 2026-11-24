import { expect, test } from '@playwright/test';
import { signIn } from './helpers';

// SC1 (UX spec 4.1): an administrator registers a project, copies the access key and sees the first queries.
test('SC1: connect an application and see the first collected queries', async ({ page }) => {
  await signIn(page, 'admin@example.org');

  // SC1.2: project switcher > All projects
  await page.getByRole('button', { name: /Project/ }).click();
  await page.getByRole('link', { name: 'All projects' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Projects' })).toBeVisible();

  // SC1.3 with SC1-E2: empty name, then a name already used in another letter case
  await page.getByRole('button', { name: 'Register project' }).click();
  const dialog = page.getByRole('dialog', { name: 'Register project' });
  await dialog.getByRole('button', { name: 'Register' }).click();
  await expect(dialog.getByText('Enter a project name.')).toBeVisible();
  await dialog.getByLabel('Project name').fill('SPRING PETCLINIC');
  await dialog.getByRole('button', { name: 'Register' }).click();
  await expect(
    dialog.getByText('A project named "SPRING PETCLINIC" already exists. Choose another name.'),
  ).toBeVisible();
  await expect(dialog.getByLabel('Project name')).toHaveValue('SPRING PETCLINIC');

  await dialog.getByLabel('Project name').fill('Owners Service');
  await dialog.getByRole('button', { name: 'Register' }).click();

  // SC1.4: the key is shown once; "Copy" gives S-01
  const keyDialog = page.getByRole('dialog', { name: 'Project registered' });
  await expect(
    keyDialog.getByText('Copy the access key now. It is shown only once and cannot be recovered.'),
  ).toBeVisible();
  const key = await keyDialog.getByLabel('Access key').inputValue();
  expect(key).toMatch(/^qopt_/);
  await keyDialog.getByRole('button', { name: 'Copy', exact: true }).click();
  await expect(page.getByText('Access key copied.')).toBeVisible();
  await expect(keyDialog.getByRole('button', { name: 'Copied' })).toBeVisible();

  // SC1.5-SC1.6: connection steps, waiting for the first queries
  await keyDialog.getByRole('button', { name: 'Continue to connection steps' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Project settings' })).toBeVisible();
  await expect(page.getByText(/Waiting for the first queries from Owners Service/)).toBeVisible();

  // SC1.7: the platform reports the first data (the mock answers on the third check, 5 s apart)
  await expect(
    page.getByText(
      'First queries received: 1,840 queries from 6 endpoints. Values inside queries are hidden.',
    ),
  ).toBeVisible({ timeout: 30_000 });
  await page.getByRole('link', { name: 'Open problems' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Problems' })).toBeVisible();
});
