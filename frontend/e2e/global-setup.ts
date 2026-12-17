import type { FullConfig } from '@playwright/test';
import { ALL_RUNS, describeRemoved, newRunLabel, removeTestData } from './test-data';

// Runs once before the journeys. First sweeps up after any earlier run that was killed
// before its teardown, then labels this run. One run at a time is assumed (workers: 1).
export default async function globalSetup(config: FullConfig) {
  const baseURL = String(config.projects[0].use.baseURL);
  const swept = await removeTestData(baseURL, ALL_RUNS);
  console.log(`Swept leftovers from earlier test runs: ${describeRemoved(swept)}`);
  process.env.E2E_RUN_LABEL = newRunLabel();
  console.log(`Test run ${process.env.E2E_RUN_LABEL}`);
}
