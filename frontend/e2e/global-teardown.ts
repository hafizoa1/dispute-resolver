import type { FullConfig } from '@playwright/test';
import { currentRunLabel, describeRemoved, removeTestData } from './test-data';

// Runs once after the journeys, whether they passed or failed.
export default async function globalTeardown(config: FullConfig) {
  const baseURL = String(config.projects[0].use.baseURL);
  const runLabel = currentRunLabel();
  const removed = await removeTestData(baseURL, runLabel);
  console.log(`Cleaned up test run ${runLabel}: ${describeRemoved(removed)}`);
}
