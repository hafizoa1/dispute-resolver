import { expect, test } from '@playwright/test';
import { breadcrumb, card, defenceBox, runPreset, savedDefenceText, valueOf } from './support';

// DR-M03: real browser -> Spring -> Docker Postgres journeys. Every journey creates its
// own data through the demo simulator with fresh references, so the file can be re-run.

test.beforeAll(async ({ request }) => {
  const status = await request.get('/api/demo/status');
  expect(status.ok(), 'Backend must run with the demo profile (see README, "Browser smoke tests")').toBe(true);
});

// The most important journey - the smoke test.
test('smoke: split sale appears in the inbox, amounts stay separate, receipt-only approval is refused', async ({ page }) => {
  await page.goto('/');
  await expect(page.getByRole('heading', { name: 'Disputes' })).toBeVisible();

  const disputeId = await runPreset(page, 'RRN notice: split sale');

  await page.goto('/');
  const inboxLink = page.locator(`a[href="/disputes/${disputeId}"]`);
  await expect(inboxLink).toBeVisible();
  await inboxLink.click();

  // Disputed amount, matched card payment and receipt are separate records.
  await expect(valueOf(page, 'Disputed card amount')).toContainText('(2000000)');
  const payment = card(page, 'Matched card payment');
  const providerReference = (await valueOf(payment, 'Provider reference').innerText()).trim();
  expect(providerReference).toMatch(/^MP-DEMO-/);
  await expect(valueOf(payment, 'RRN')).toHaveText(/^000000\d{6}$/);
  await expect(valueOf(payment, 'Status')).toHaveText('APPROVED');

  const receipt = card(page, 'Till receipt: matched');
  const runId = providerReference.replace('MP-DEMO-', '');
  // The right receipt - not the lookalike sale created at the same moment.
  await expect(valueOf(receipt, 'Order')).toHaveText(`ORD-DEMO-${runId}`);
  await expect(valueOf(receipt, 'Receipt total')).toContainText('(3000000)');
  await expect(valueOf(receipt, 'Paid by card')).toContainText('(2000000)');
  await expect(valueOf(receipt, 'Paid by card')).toContainText(`PAY-DEMO-${runId}`);
  await expect(valueOf(receipt, 'Paid in cash')).toContainText('(1000000)');

  // Receipt-only rebuttal of "service not received": blocked on screen...
  await defenceBox(page).fill('The customer was served; the receipt shows the order was paid.');
  await page.getByRole('button', { name: 'Save and preview defence' }).click();
  await expect(page.getByText('Approval is blocked:').first()).toBeVisible();
  await expect(page.getByRole('button', { name: 'Approve defence' })).toBeDisabled();

  // ...and refused by the server even with a current fingerprint.
  const preview = await page.request.post(`/api/disputes/${disputeId}/defence/preview`, { data: { evidenceIds: [] } });
  const { fingerprint } = await preview.json();
  const approve = await page.request.post(`/api/disputes/${disputeId}/defence/approve`, {
    data: { evidenceIds: [], fingerprint },
  });
  expect(approve.status()).toBe(422);
  expect((await approve.json()).blockers.length).toBeGreaterThan(0);
});

test('missing, ambiguous and unlinked matches attach no receipt', async ({ page }) => {
  const cases = [
    { preset: 'RRN notice: RRN missing', reason: 'no RRN' },
    { preset: 'RRN notice: two payments share the RRN', reason: '2 approved card payments' },
    { preset: 'RRN notice: no checkout link', reason: 'No till order in this business is linked' },
  ];
  for (const { preset, reason } of cases) {
    const disputeId = await runPreset(page, preset);
    await page.goto(`/disputes/${disputeId}`);

    const needsReview = card(page, 'Till receipt: needs review');
    await expect(needsReview, preset).toContainText(reason);
    await expect(card(page, 'Till receipt: matched'), preset).toHaveCount(0);
    await expect(card(page, 'Matched card payment'), preset).toHaveCount(0);
  }
});

test('DR-01 manual upload: an approved snapshot reads back unchanged', async ({ page }) => {
  const disputeId = await runPreset(page, 'DR-01 manual upload');
  await page.goto(`/disputes/${disputeId}`);

  await page.getByLabel('File (max 10 MB)').setInputFiles({
    name: 'bill.txt', mimeType: 'text/plain', buffer: Buffer.from('Bill: table 4, NGN 20,000 paid by card.'),
  });
  await page.getByRole('button', { name: 'Upload' }).click();
  await expect(page.getByRole('link', { name: 'bill.txt' })).toBeVisible();
  await page.getByRole('button', { name: 'Add observation' }).click();
  await page.getByLabel('What does this record show?').fill('The bill for the disputed order.');
  await page.getByRole('button', { name: 'Save observation' }).click();
  await page.getByLabel('Include in defence').check();

  await defenceBox(page).fill('Original approved defence.');
  await page.getByRole('button', { name: 'Save and preview defence' }).click();
  await page.getByRole('button', { name: 'Approve defence' }).click();

  await expect(page).toHaveURL(/\/approvals\//);
  const approvalUrl = page.url();
  await expect(page.locator('blockquote')).toHaveText('Original approved defence.');

  await breadcrumb(page).getByRole('link', { name: /^Dispute / }).click();
  await defenceBox(page).fill('Edited after approval.');
  await page.getByRole('button', { name: 'Save defence' }).click();
  await expect(page.getByText('Saved', { exact: true })).toBeVisible();

  await page.goto(approvalUrl);
  await expect(page.locator('blockquote')).toHaveText('Original approved defence.');
});

test('stale preview: approval refused, untouched tab picks up the newer defence', async ({ page, context }) => {
  const disputeId = await runPreset(page, 'DR-01 manual upload');
  const tabA = page;
  const tabB = await context.newPage();

  await tabA.goto(`/disputes/${disputeId}`);
  await defenceBox(tabA).fill('Version from tab A.');
  await tabA.getByRole('button', { name: 'Save and preview defence' }).click();
  await expect(tabA.getByRole('button', { name: 'Approve defence' })).toBeEnabled();

  await tabB.goto(`/disputes/${disputeId}`);
  await defenceBox(tabB).fill('Version from tab B.');
  await tabB.getByRole('button', { name: 'Save defence' }).click();
  await expect(tabB.getByText('Saved', { exact: true })).toBeVisible();

  await tabA.getByRole('button', { name: 'Approve defence' }).click();
  await expect(tabA.getByText('The case changed after this preview')).toBeVisible();
  await expect(tabA).not.toHaveURL(/\/approvals\//);
  await expect(defenceBox(tabA)).toHaveValue('Version from tab B.');
});

test('edited tab keeps its text and cannot overwrite a newer saved defence', async ({ page, context }) => {
  const disputeId = await runPreset(page, 'DR-01 manual upload');
  const tabA = page;
  const tabB = await context.newPage();

  await tabA.goto(`/disputes/${disputeId}`);
  await defenceBox(tabA).fill('First saved version.');
  await tabA.getByRole('button', { name: 'Save defence' }).click();
  await expect(tabA.getByText('Saved', { exact: true })).toBeVisible();

  await tabB.goto(`/disputes/${disputeId}`);
  await defenceBox(tabB).fill('Newer version from tab B.');
  await tabB.getByRole('button', { name: 'Save defence' }).click();
  await expect(tabB.getByText('Saved', { exact: true })).toBeVisible();

  // Tab A never saw tab B's save, and now edits and saves.
  await defenceBox(tabA).fill('My unsaved edit in tab A.');
  await tabA.getByRole('button', { name: 'Save defence' }).click();

  await expect(tabA.getByText('The saved defence was changed somewhere else')).toBeVisible();
  await expect(defenceBox(tabA)).toHaveValue('My unsaved edit in tab A.');
  expect(await savedDefenceText(tabA, disputeId)).toBe('Newer version from tab B.');
});

test('inbox filter survives a reload', async ({ page }) => {
  await page.goto('/');
  await page.getByRole('button', { name: 'Open', exact: true }).click();
  await expect(page).toHaveURL(/\?status=OPEN$/);
  await page.reload();
  await expect(page.getByRole('button', { name: 'Open', exact: true })).toHaveAttribute('aria-pressed', 'true');
  await expect(page.getByRole('button', { name: 'All', exact: true })).toHaveAttribute('aria-pressed', 'false');
});

test('malformed and unknown links have a route back', async ({ page }) => {
  const links = [
    { url: '/disputes/g', message: "We couldn't find that dispute" },
    { url: '/disputes/00000000-0000-0000-0000-000000000000', message: "We couldn't find that dispute" },
    { url: '/disputes/00000000-0000-0000-0000-000000000000/approvals/g', message: "We couldn't find that approval" },
  ];
  for (const { url, message } of links) {
    await page.goto(url);
    await expect(page.getByRole('heading', { name: message }), url).toBeVisible();
    await expect(page.getByText('Failed to convert'), url).toHaveCount(0);
    await page.getByRole('link', { name: 'Back to your disputes' }).click();
    await expect(page.getByRole('heading', { name: 'Disputes' }), url).toBeVisible();
  }
  await page.goto('/no-such-page');
  await expect(page.getByRole('heading', { name: 'Page not found' })).toBeVisible();
});

test('next steps: split sale, ambiguous match, then an attached but unselected service record', async ({ page }) => {
  const nextSteps = card(page, 'What to do next');

  const splitSaleId = await runPreset(page, 'RRN notice: split sale');
  await page.goto(`/disputes/${splitSaleId}`);
  await expect(nextSteps).toContainText('The receipt links the payment, but doesn’t show the meal was served.');
  await expect(nextSteps).toContainText('Upload a record that shows the service was provided');
  await expect(nextSteps).toContainText('Deadline unknown: check the original notice');
  await expect(valueOf(page, 'Response deadline')).toHaveText('unknown: check the original notice');

  // Attach a kitchen ticket declared to show the meal was served, but don't select it.
  const rrn = (await valueOf(page, 'RRN').first().innerText()).trim();
  await page.getByLabel('File (max 10 MB)').setInputFiles({
    name: 'kitchen-ticket.txt', mimeType: 'text/plain', buffer: Buffer.from('Kitchen ticket: table 4, served.'),
  });
  await page.getByRole('button', { name: 'Upload' }).click();
  await page.getByRole('button', { name: 'Add observation' }).click();
  await page.getByLabel('What does this record show?').fill('The kitchen ticket for the disputed order.');
  await page.getByLabel('Payment reference this record is for').fill(rrn);
  await page.getByLabel('I declare this record shows the meal or service was provided').check();
  await page.getByRole('button', { name: 'Save observation' }).click();

  await expect(nextSteps).toContainText('kitchen-ticket.txt: You marked this record as evidence of service. Select it and preview.');
  await expect(nextSteps).not.toContainText('Upload');

  await page.getByLabel('Include in defence').check();
  await expect(nextSteps).toContainText('Write your defence, then preview and approve it.');
  await expect(nextSteps).not.toContainText('Select it');

  const ambiguousId = await runPreset(page, 'RRN notice: two payments share the RRN');
  await page.goto(`/disputes/${ambiguousId}`);
  await expect(nextSteps).toContainText('couldn\'t be linked to a till receipt');
  await expect(nextSteps).toContainText('Check the RRN and original transaction date');
  await expect(nextSteps).not.toContainText('receipt links the payment');
});

test('an approval says it was approved locally and not submitted', async ({ page }) => {
  const disputeId = await runPreset(page, 'DR-01 manual upload');
  await page.goto(`/disputes/${disputeId}`);
  await defenceBox(page).fill('Approved locally only.');
  await page.getByRole('button', { name: 'Save and preview defence' }).click();
  await page.getByRole('button', { name: 'Approve defence' }).click();
  await expect(page).toHaveURL(/\/approvals\//);
  await expect(page.getByText('Approved locally. Not submitted.')).toBeVisible();

  await breadcrumb(page).getByRole('link', { name: /^Dispute / }).click();
  await expect(page.getByText('Approved locally. Not submitted.')).toHaveCount(0);
});

test('a resent notice keeps one case; different details flag it without overwriting', async ({ page }) => {
  const disputeId = await runPreset(page, 'Notice sent again');
  await page.goto(`/disputes/${disputeId}`);

  await expect(valueOf(page, 'Disputed card amount')).toContainText('(2000000)');
  await expect(card(page, 'What to do next'))
    .toContainText('A later notice with this case ID had different details (amountMinor: case has 2000000, this notice has 2500000)');

  const caseId = (await page.getByRole('heading', { level: 1 }).innerText()).replace('Dispute ', '');
  const disputes = await (await page.request.get('/api/disputes')).json();
  expect(disputes.filter((d: { providerDisputeReference: string }) => d.providerDisputeReference === caseId)).toHaveLength(1);
});

test('every page has a way back: header nav and breadcrumbs', async ({ page }) => {
  const mainNav = page.getByRole('navigation', { name: 'Main' });
  const disputeId = await runPreset(page, 'DR-01 manual upload');
  await expect(mainNav.getByRole('link', { name: 'Simulator (demo)' })).toHaveAttribute('aria-current', 'page');

  // Simulator -> inbox through the header.
  await mainNav.getByRole('link', { name: 'Disputes' }).click();
  await expect(page.getByRole('heading', { name: 'Disputes', level: 1 })).toBeVisible();
  await expect(mainNav.getByRole('link', { name: 'Disputes' })).toHaveAttribute('aria-current', 'page');

  // Case -> inbox through the breadcrumb; the case still counts as part of Disputes.
  await page.goto(`/disputes/${disputeId}`);
  await expect(mainNav.getByRole('link', { name: 'Disputes' })).toHaveAttribute('aria-current', 'page');
  await breadcrumb(page).getByRole('link', { name: 'Disputes' }).click();
  await expect(page).toHaveURL(/\/$/);

  // Approval -> case -> inbox through the breadcrumbs.
  await page.goto(`/disputes/${disputeId}`);
  await defenceBox(page).fill('Navigation check.');
  await page.getByRole('button', { name: 'Save and preview defence' }).click();
  await page.getByRole('button', { name: 'Approve defence' }).click();
  await expect(page).toHaveURL(/\/approvals\//);
  await expect(breadcrumb(page).getByText('Approved defence')).toHaveAttribute('aria-current', 'page');
  await breadcrumb(page).getByRole('link', { name: /^Dispute / }).click();
  await expect(page).toHaveURL(new RegExp(`/disputes/${disputeId}$`));
  await breadcrumb(page).getByRole('link', { name: 'Disputes' }).click();
  await expect(page.getByRole('heading', { name: 'Disputes', level: 1 })).toBeVisible();
});
