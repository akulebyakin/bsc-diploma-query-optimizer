import { expect, test } from '@playwright/test';
import { SignInPage, SuggestionsPage, VerificationPage } from './pages';

// SC3 (UX spec 4.3): the tech lead decides on a tested suggestion; other roles see the decision, not the buttons.
test('SC3: the tech lead finds a tested suggestion and rejects it with a reason', async ({ page }) => {
  const shell = await SignInPage.as(page, 'techLead');

  // SC3.1: the queue of decisions is Suggestions filtered by "Tested"
  await shell.openSection('Suggestions');
  const suggestions = new SuggestionsPage(page);
  await expect(suggestions.heading).toBeVisible();
  await suggestions.filterStatus('Tested');
  await expect(page).toHaveURL(/status=VERIFIED/);
  await expect(suggestions.rows).toHaveCount(2);
  await suggestions.open('Load visits in batches');

  // SC3.2-SC3.3: the result with the decision panel
  const result = new VerificationPage(page);
  await expect(result.answer).toBeVisible();
  await expect(result.accept).toBeEnabled();

  // SC3.4b with SC3-E1: a reason shorter than 10 characters is refused (V-10), then a valid one is saved
  const dialog = await result.rejectWithReason('too slow');
  await expect(
    dialog.getByText('Write why you reject this suggestion (at least 10 characters). The team will see it.'),
  ).toBeVisible();
  await result.rejectWithReason('The batch size hides a missing index on visits.pet_id.');
  await expect(shell.message('Suggestion rejected. The reason is saved in the history.')).toBeVisible();
  await expect(result.reopen).toBeVisible();
  await result.showEvidence('History');
  await expect(result.history.getByRole('listitem').first()).toContainText(/^Rejected by A\. P\./);
  await expect(result.history.getByRole('listitem').first()).toContainText(
    'The batch size hides a missing index on visits.pet_id.',
  );
});

test('SC3: the tech lead accepts a suggestion with a note and reopens the decision', async ({ page }) => {
  const shell = await SignInPage.as(page, 'techLead', '/projects/1/verifications/301');
  const result = new VerificationPage(page);
  await expect(result.answer).toBeVisible();

  // SC3.4a: accept with a note
  await result.acceptWithNote('Clear gain on the owners search.');
  await expect(
    shell.message('Suggestion accepted. Apply the change in your code or a migration.'),
  ).toBeVisible();
  await expect(result.inSummary('Accepted')).toBeVisible();

  // C-04: reopening returns the suggestion to "Tested", the history keeps the decision
  await result.reopenDecision();
  await expect(result.accept).toBeEnabled();
  await result.showEvidence('History');
  await expect(result.history).toContainText('Accepted by A. P.');
});

test('SC3: an inconclusive result cannot be accepted (I-08)', async ({ page }) => {
  await SignInPage.as(page, 'techLead', '/projects/1/verifications/302');
  const result = new VerificationPage(page);
  await expect(result.answer).toBeVisible();
  await expect(result.accept).toHaveCount(0);
  const decision = page.getByRole('region', { name: 'Decision' });
  await decision.getByRole('button', { name: 'More information' }).click();
  await expect(decision.getByRole('note')).toHaveText(
    'Only suggestions with the verdict "Improves" can be accepted.',
  );
  await expect(page.getByRole('link', { name: 'Verify again with more runs' })).toBeVisible();
});

test('SC3 roles: a developer sees the status and history but not the decision buttons', async ({ page }) => {
  await SignInPage.as(page, 'developer', '/projects/1/verifications/301');
  const result = new VerificationPage(page);
  await expect(result.answer).toBeVisible();
  await expect(result.decision).toBeVisible();
  await result.showEvidence('History');
  await expect(result.history).toBeVisible();
  await expect(result.decision.getByRole('button')).toHaveCount(0);
});
