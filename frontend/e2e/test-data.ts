import { request } from '@playwright/test';

// Every browser test run labels what it creates (E2ERUN + a UTC timestamp) and removes it
// at the end through the demo-only cleanup endpoint. "E2ERUN" alone matches every run.
export const ALL_RUNS = 'E2ERUN';

export function newRunLabel(now: Date = new Date()): string {
  const timestamp = now.toISOString().replace(/\D/g, '').slice(0, 14);
  return `${ALL_RUNS}${timestamp}`;
}

export function currentRunLabel(): string {
  const label = process.env.E2E_RUN_LABEL;
  if (!label) {
    throw new Error('E2E_RUN_LABEL is not set: run the journeys with "npm run e2e" so global setup labels the run.');
  }
  return label;
}

interface Removed {
  disputes: number;
  evidence: number;
  approvals: number;
  tillOrders: number;
  payments: number;
}

export async function removeTestData(baseURL: string, runLabel: string): Promise<Removed> {
  const context = await request.newContext({ baseURL });
  try {
    const response = await context.delete(`/api/demo/test-data?runLabel=${runLabel}`);
    if (!response.ok()) {
      throw new Error(`Cleanup of ${runLabel} failed (${response.status()}): ${await response.text()}`);
    }
    return await response.json();
  } finally {
    await context.dispose();
  }
}

export function describeRemoved({ disputes, evidence, approvals, tillOrders, payments }: Removed): string {
  return `${disputes} disputes, ${evidence} evidence, ${approvals} approvals, ${tillOrders} till orders, `
    + `${payments} card payments`;
}
