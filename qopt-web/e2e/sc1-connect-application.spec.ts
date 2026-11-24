import { expect, test } from '@playwright/test';
import { ConnectionPage, ProblemsPage, ProjectsPage, SignInPage } from './pages';

// SC1 (UX spec 4.1): an administrator registers a project, copies the access key and sees the first queries.
test('SC1: connect an application and see the first collected queries', async ({ page }) => {
  const shell = await SignInPage.as(page, 'admin');

  // SC1.2: project switcher > All projects
  await shell.openAllProjects();
  const projects = new ProjectsPage(page);
  await expect(projects.heading).toBeVisible();

  // SC1.3 with SC1-E2: empty name, then a name already used in another letter case
  const register = await projects.openRegisterDialog();
  await register.submit();
  await expect(register.fieldError('Enter a project name.')).toBeVisible();
  await register.submit('SPRING PETCLINIC');
  await expect(
    register.fieldError('A project named "SPRING PETCLINIC" already exists. Choose another name.'),
  ).toBeVisible();
  await expect(register.name).toHaveValue('SPRING PETCLINIC');
  await register.submit('Owners Service');

  // SC1.4: the key is shown once; "Copy" gives S-01
  await expect(
    register.keyDialog.getByText('Copy the access key now. It is shown only once and cannot be recovered.'),
  ).toBeVisible();
  await expect(register.accessKey).toHaveValue(/^qopt_/);
  await register.copy.click();
  await expect(shell.message('Access key copied.')).toBeVisible();
  await expect(register.copied).toBeVisible();

  // SC1.5-SC1.6: connection steps, waiting for the first queries
  await register.continueButton.click();
  const connection = new ConnectionPage(page);
  await expect(connection.heading).toBeVisible();
  await expect(connection.waitingFor('Owners Service')).toBeVisible();

  // SC1.7: the platform reports the first data (the mock answers on the third check, 5 s apart)
  await expect(connection.firstQueries('1,840', 6)).toBeVisible({ timeout: 30_000 });
  await connection.openProblems.click();
  await expect(new ProblemsPage(page).heading).toBeVisible();
});
