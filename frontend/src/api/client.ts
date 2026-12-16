import type {
  CaseView, CreateDisputeInput, CreateTillOrderInput, DefenceApproval, DefencePreview, DemoCardPaymentInput,
  DemoStatus, Dispute, DisputeStatus, Evidence, Problem, Review, TillOrder,
} from './types';

// Every non-2xx response becomes an ApiError carrying the server's ProblemDetail, so
// screens can branch on status (409 stale preview, 422 blocked approval) without
// re-parsing anything.
export class ApiError extends Error {
  constructor(public readonly problem: Problem) {
    super(problem.detail ?? problem.title ?? `Request failed (${problem.status})`);
  }
}

export function hasStatus(error: unknown, status: number): error is ApiError {
  return error instanceof ApiError && error.problem.status === status;
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, init);
  if (!response.ok) {
    let problem: Problem = { status: response.status };
    try {
      problem = { ...(await response.json()), status: response.status };
    } catch {
      // non-JSON error body: keep the status alone
    }
    throw new ApiError(problem);
  }
  return response.json() as Promise<T>;
}

function json(method: string, body: unknown): RequestInit {
  return { method, headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(body) };
}

const disputes = (id: string) => `/api/disputes/${encodeURIComponent(id)}`;

export const api = {
  getCase: (id: string) => request<CaseView>(`${disputes(id)}/case`),
  getReview: (id: string) => request<Review>(`${disputes(id)}/review`),

  // expectedDefenceText = the saved text this edit started from; the server refuses (409)
  // if the defence has changed since, instead of overwriting it.
  saveDefence: (id: string, defenceText: string, expectedDefenceText: string) =>
    request<Dispute>(`${disputes(id)}/defence`, json('PUT', { defenceText, expectedDefenceText })),

  uploadEvidence: (id: string, file: File, description: string) => {
    const form = new FormData();
    form.append('file', file);
    if (description.trim()) form.append('description', description);
    return request<Evidence>(`${disputes(id)}/evidence`, { method: 'POST', body: form });
  },

  saveObservation: (id: string, evidenceId: string, body: {
    observationText: string;
    documentedTransactionReference: string;
    showsServiceDelivered: boolean;
  }) => request<Evidence>(`${disputes(id)}/evidence/${evidenceId}/observation`, json('PUT', body)),

  evidenceFileUrl: (id: string, evidenceId: string) => `${disputes(id)}/evidence/${evidenceId}/file`,

  previewDefence: (id: string, evidenceIds: string[]) =>
    request<DefencePreview>(`${disputes(id)}/defence/preview`, json('POST', { evidenceIds })),

  approveDefence: (id: string, evidenceIds: string[], fingerprint: string) =>
    request<DefenceApproval>(`${disputes(id)}/defence/approve`, json('POST', { evidenceIds, fingerprint })),

  getApproval: (id: string, approvalId: string) =>
    request<DefenceApproval>(`${disputes(id)}/defence/approvals/${approvalId}`),

  createDispute: (input: CreateDisputeInput) => request<Dispute>('/api/disputes', json('POST', input)),

  // Newest first. No status = all disputes.
  listDisputes: (status: DisputeStatus | null) => {
    const query = new URLSearchParams();
    if (status) query.set('status', status);
    return request<Dispute[]>(`/api/disputes?${query}`);
  },

  // Demo profile only. Outside it these paths don't exist (404).
  getDemoStatus: () => request<DemoStatus>('/api/demo/status'),
  createTillOrder: (input: CreateTillOrderInput) => request<TillOrder>('/api/till-orders', json('POST', input)),
  sendDemoCardPayment: (input: DemoCardPaymentInput) =>
    request<{ webhookId: string }>('/api/demo/card-payments', json('POST', input)),
};
