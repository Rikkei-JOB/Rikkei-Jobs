"use client";

import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import type {
  SelfAssessmentTemplate,
  SubmitSelfAssessmentPayload,
} from "@/interface/self-assessment";
import {
  getNextAllowedAt,
  selfAssessmentService,
} from "@/services/self-assessment.service";

// Khoá cache gắn với id người đăng nhập để tài khoản khác trong cùng tab không đọc nhầm dữ liệu.
export const selfAssessmentKeys = {
  all: (viewerId: string | null | undefined) => ["self-assessment", viewerId ?? null] as const,
  template: (viewerId: string | null | undefined) =>
    [...selfAssessmentKeys.all(viewerId), "template"] as const,
};

/** Đọc khung tự đánh giá năng lực hiện tại của ứng viên. */
export function useSelfAssessmentTemplate() {
  const viewerId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: selfAssessmentKeys.template(viewerId),
    queryFn: selfAssessmentService.template,
    retry: false,
    staleTime: 0,
    refetchOnWindowFocus: false,
  });
}

/** Gửi bản tự đánh giá năng lực và đồng bộ lại trạng thái khoá trong cache. */
export function useSubmitSelfAssessment() {
  const viewerId = useAuthStore((s) => s.user?.id);
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (payload: SubmitSelfAssessmentPayload) => selfAssessmentService.submit(payload),
    retry: false,
    onSuccess: (created) => {
      queryClient.setQueryData<SelfAssessmentTemplate>(
        selfAssessmentKeys.template(viewerId),
        (current) => (current ? { ...current, nextAllowedAt: created.nextAllowedAt } : undefined),
      );
      void queryClient.invalidateQueries({
        queryKey: ["skill-comparison", viewerId ?? null],
      });
    },
    onError: (error) => {
      if (getNextAllowedAt(error) !== null) {
        void queryClient.invalidateQueries({
          queryKey: selfAssessmentKeys.template(viewerId),
        });
      }
    },
  });
}
