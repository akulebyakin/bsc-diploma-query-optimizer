import { expect, test } from '@playwright/test';
import { ProblemDetails, ProblemsPage, SignInPage, VerificationPage, VerifyPage } from './pages';

// SC2 (UX spec 4.2): from a slow endpoint to the problem, its tested suggestion and the verification result.
test('SC2: open a problem and see the verification result', async ({ page }) => {
  await SignInPage.as(page, 'developer', '/projects/1/problems');
  const problems = new ProblemsPage(page);

  // SC2.1: filter by endpoint; most expensive problem first
  await problems.filter('Endpoint', 'GET /owners');
  await expect(page).toHaveURL(/endpoint=GET\+%2Fowners/);
  await expect(problems.rows.first()).toContainText('Too many queries per request');
  await expect(problems.rows.nth(1)).toContainText('Same query repeated: visits');
  await expect(problems.rows.nth(1)).toContainText('62%');

  // SC2.2: the detail pane with the repeat strip, the query and the place in code
  await problems.openProblem('Same query repeated: visits');
  const details = ProblemDetails.pane(page, 'Same query repeated: visits');
  await expect(details.title).toHaveText('The same query runs 14 times in one request');
  await expect(details.repeatStrip).toHaveAccessibleName(
    '21 queries; queries 4-6, 8-10, 12-13, 15-17, 19-21 are the same repeated query',
  );
  await expect(details.placeInCode('OwnerController.processFindForm()')).toBeVisible();

  // SC2.5: the tested suggestion opens its result
  await details.openResult.click();
  const result = new VerificationPage(page);
  await expect(result.answer).toBeVisible();
  await expect(result.inSummary('Improves')).toBeVisible();
  await expect(result.inSummary('4.5x faster')).toBeVisible();
  await expect(result.runsChart).toHaveAccessibleName(/10 runs before the change, median 14.2 ms/);
  await expect(result.inSummary('95% range 4.3x to 4.8x')).toBeVisible();

  // Evidence on demand: 10 runs before, 10 after, plus the header row
  await result.showMeasuredRuns();
  await expect(result.measuredRuns.getByRole('row')).toHaveCount(21);
});

test('SC2: start a verification and follow its progress', async ({ page }) => {
  await SignInPage.as(page, 'developer');
  const details = await ProblemDetails.gotoFullPage(page, 1, 105);
  await expect(details.title).toHaveText('The database reads all 400,000 rows of visits');
  await details.verify.click();

  const verify = new VerifyPage(page);
  await expect(verify.heading).toBeVisible();
  // SC2-E1: runs out of range (V-08)
  await verify.setRuns('5');
  await expect(
    verify.message('Enter a whole number from 10 to 50. At least 10 runs are needed for a reliable verdict.'),
  ).toBeVisible();
  await verify.moreRuns.click();
  await expect(verify.runs).toHaveValue('10');

  await verify.start.click();
  const progress = new VerificationPage(page);
  await expect(progress.progressHeading).toBeVisible();
  await expect(
    page.getByText(
      'You can leave this page. The verification continues and its result appears under Verifications.',
    ),
  ).toBeVisible();
  await expect(progress.currentStep).toBeVisible({ timeout: 15_000 });
});
