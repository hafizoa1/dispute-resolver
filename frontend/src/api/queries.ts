import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, hasStatus } from './client';
import type { DefenceApproval, DisputeStatus } from './types';
import type { Scenario } from '../lib/scenarios';

export const disputeKeys = {
  lists: () => ['disputes', 'list'] as const,
  list: (status: DisputeStatus | null) => ['disputes', 'list', status ?? 'ALL'] as const,
  case: (disputeId: string) => ['disputes', disputeId, 'case'] as const,
  review: (disputeId: string) => ['disputes', disputeId, 'review'] as const,
  approval: (disputeId: string, approvalId: string) =>
    ['disputes', disputeId, 'approvals', approvalId] as const,
};

export function useDisputes(status: DisputeStatus | null) {
  return useQuery({ queryKey: disputeKeys.list(status), queryFn: () => api.listDisputes(status) });
}

export function useCaseView(disputeId: string) {
  return useQuery({ queryKey: disputeKeys.case(disputeId), queryFn: () => api.getCase(disputeId) });
}

export function useReview(disputeId: string) {
  return useQuery({ queryKey: disputeKeys.review(disputeId), queryFn: () => api.getReview(disputeId) });
}

// 404 means demo mode is off - an answer, not a failure, so it's never retried.
export function useDemoStatus() {
  return useQuery({ queryKey: ['demo', 'status'], queryFn: api.getDemoStatus });
}

// A scenario creates a dispute, so the inbox lists are out of date afterwards.
export function useRunScenario() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: ({ scenario, runLabel }: { scenario: Scenario; runLabel: string | null }) => scenario.run(runLabel),
    onSuccess: () => queryClient.invalidateQueries({ queryKey: disputeKeys.lists() }),
  });
}

// An approval is a frozen snapshot: once loaded it can never change, so never refetch it.
export function useApproval(disputeId: string, approvalId: string) {
  return useQuery({
    queryKey: disputeKeys.approval(disputeId, approvalId),
    queryFn: () => api.getApproval(disputeId, approvalId),
    staleTime: Infinity,
  });
}

// Anything that changes the case (defence, evidence, observations) refreshes both the
// case view and the review, which are computed from the same records.
function useRefreshCase(disputeId: string) {
  const queryClient = useQueryClient();
  return () => Promise.all([
    queryClient.invalidateQueries({ queryKey: disputeKeys.case(disputeId) }),
    queryClient.invalidateQueries({ queryKey: disputeKeys.review(disputeId) }),
  ]);
}

export function useSaveDefence(disputeId: string) {
  const refreshCase = useRefreshCase(disputeId);
  return useMutation({
    mutationFn: (input: { defenceText: string; expectedDefenceText: string }) =>
      api.saveDefence(disputeId, input.defenceText, input.expectedDefenceText),
    onSuccess: refreshCase,
    onError: (error) => {
      // 409: saved elsewhere since this edit began. Reload so the editor shows the newer
      // version alongside the merchant's text and asks them to choose.
      if (hasStatus(error, 409)) {
        return refreshCase();
      }
    },
  });
}

export function useUploadEvidence(disputeId: string) {
  const refreshCase = useRefreshCase(disputeId);
  return useMutation({
    mutationFn: (input: { file: File; description: string }) =>
      api.uploadEvidence(disputeId, input.file, input.description),
    onSuccess: refreshCase,
  });
}

export function useSaveObservation(disputeId: string) {
  const refreshCase = useRefreshCase(disputeId);
  return useMutation({
    mutationFn: (input: {
      evidenceId: string;
      observationText: string;
      documentedTransactionReference: string;
      showsServiceDelivered: boolean;
    }) => {
      const { evidenceId, ...body } = input;
      return api.saveObservation(disputeId, evidenceId, body);
    },
    onSuccess: refreshCase,
  });
}

// A POST, but it changes nothing on the server - the result is held by the caller.
export function usePreviewDefence(disputeId: string) {
  return useMutation({
    mutationFn: (evidenceIds: string[]) => api.previewDefence(disputeId, evidenceIds),
  });
}

export function useApproveDefence(disputeId: string) {
  const queryClient = useQueryClient();
  const refreshCase = useRefreshCase(disputeId);
  return useMutation({
    mutationFn: (input: { evidenceIds: string[]; fingerprint: string }) =>
      api.approveDefence(disputeId, input.evidenceIds, input.fingerprint),
    onSuccess: (approval: DefenceApproval) => {
      queryClient.setQueryData(disputeKeys.approval(disputeId, approval.id), approval);
    },
    onError: (error) => {
      // 409: the case changed since the preview (e.g. edited in another tab). Reload it
      // so the page shows what actually changed before the merchant previews again.
      if (hasStatus(error, 409)) {
        return refreshCase();
      }
    },
  });
}
