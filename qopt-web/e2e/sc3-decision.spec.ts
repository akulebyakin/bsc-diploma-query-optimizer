import { expect, test } from '@playwright/test';
import { ProblemDetails, SignInPage, VerificationPage } from './pages';

// SC3 (UX spec 4.3, ADR 0107): a fix goes into the plan or the problem is rejected; the test is only evidence.
test('SC3: the tech lead rejects a problem with a reason and brings it back', async ({ page }) => {
  const shell = await SignInPage.as(page, 'techLead', '/projects/1/verifications/301');
  const result = new VerificationPage(page);
  await expect(result.answer).toBeVisible();

  // A reason shorter than 10 characters is refused (V-10), then a valid one is saved.
  const dialog = await result.rejectWithReason('too slow');
  await expect(dialog.getByRole('alert').or(dialog.getByText(/at least 10 characters/))).toBeVisible();
  await result.rejectWithReason('The batch size hides a missing index on visits.pet_id.');
  await expect(dialog).toBeHidden();
  await expect(result.addToPlan).toHaveCount(0);

  await shell.openSection('Problems');
  await page
    .locator('label')
    .filter({ hasText: /^Rejected/ })
    .click();
  const rejected = page.getByRole('table', { name: 'Rejected problems' });
  await expect(rejected).toContainText('The batch size hides a missing index on visits.pet_id.');
  const row = rejected.getByRole('row').filter({ hasText: 'Same query repeated: visits' });
  await row.getByRole('button', { name: 'Back to To do' }).click();
  await expect(row).toHaveCount(0);

  const details = await ProblemDetails.gotoFullPage(page, 1, 101);
  await expect(details.title).toBeVisible();
});

test('SC3: a tested fix goes into the plan from its result', async ({ page }) => {
  await SignInPage.as(page, 'techLead', '/projects/1/verifications/301');
  const result = new VerificationPage(page);
  await result.addToPlan.click();
  await result.openFixPlan.click();
  await expect(page.getByRole('region', { name: 'Change the code' })).toContainText('Load visits in batches');
});

test('SC3: an unclear result offers more runs instead of the plan', async ({ page }) => {
  await SignInPage.as(page, 'techLead', '/projects/1/verifications/302');
  const result = new VerificationPage(page);
  await expect(result.answer).toBeVisible();
  await expect(result.addToPlan).toHaveCount(0);
  await expect(page.getByRole('link', { name: /^Test again/ })).toBeVisible();
});

test('SC3 roles: a developer plans fixes but does not reject problems', async ({ page }) => {
  await SignInPage.as(page, 'developer', '/projects/1/verifications/301');
  const result = new VerificationPage(page);
  await expect(result.addToPlan).toBeVisible();
  await expect(result.reject).toHaveCount(0);
});
