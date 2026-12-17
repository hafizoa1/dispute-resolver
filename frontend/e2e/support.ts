import { expect, type Locator, type Page } from '@playwright/test';
import { currentRunLabel } from './test-data';

// Runs a simulator preset (fresh references every time, labelled with this test run so
// teardown can remove them) and returns the new dispute's ID.
export async function runPreset(page: Page, title: string): Promise<string> {
  await page.goto(`/simulator?runLabel=${currentRunLabel()}`);
  const card = page.getByRole('listitem').filter({ has: page.getByRole('heading', { name: title, exact: true }) });
  await card.getByRole('button', { name: 'Run scenario' }).click();
  const caseLink = card.getByRole('link', { name: 'Open merchant case' });
  await expect(caseLink).toBeVisible();
  const href = await caseLink.getAttribute('href');
  const disputeId = href?.split('/').pop();
  if (!disputeId) {
    throw new Error(`Preset "${title}" did not link to a case`);
  }
  return disputeId;
}

// The <dd> that belongs to a <dt> label, within a card or page section.
export function valueOf(scope: Locator | Page, term: string): Locator {
  return scope.locator('dt', { hasText: term }).locator('xpath=following-sibling::dd[1]');
}

// A .card containing the given heading.
export function card(page: Page, heading: string): Locator {
  return page.locator('.card', { has: page.getByRole('heading', { name: heading, exact: true }) });
}

export function defenceBox(page: Page): Locator {
  return page.getByLabel('Defence text');
}

export async function savedDefenceText(page: Page, disputeId: string): Promise<string | null> {
  const response = await page.request.get(`/api/disputes/${disputeId}`);
  expect(response.ok()).toBe(true);
  const dispute = await response.json();
  return dispute.defenceText;
}

export function breadcrumb(page: Page): Locator {
  return page.getByRole('navigation', { name: 'Breadcrumb' });
}
