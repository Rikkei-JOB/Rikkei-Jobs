import { useQuery } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import type { ProfileEvaluationResponse } from "@/interface/evaluation";
import { api } from "@/services/api";

/** Gắn viewerId vào khoá cache để đổi tài khoản trên cùng tab không đọc nhầm kết quả phân quyền cũ. */
export const evaluationKeys = {
  byProfile: (userId: string | undefined, viewerId: string | undefined) =>
    ["profiles", userId ?? null, "evaluations", viewerId ?? null] as const,
};

export const evaluationService = {
  async getProfileEvaluations(
    userId: string,
    signal?: AbortSignal,
  ): Promise<ProfileEvaluationResponse[]> {
    const { data } = await api.get<ProfileEvaluationResponse[]>(
      `/profiles/${encodeURIComponent(userId)}/evaluations`,
      { signal },
    );
    return data;
  },
};

/** Danh sách phiếu đánh giá đã gửi (SUBMITTED) của ứng viên. */
export function useProfileEvaluations(userId: string | undefined) {
  const viewerId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: evaluationKeys.byProfile(userId, viewerId),
    queryFn: ({ signal }) => evaluationService.getProfileEvaluations(userId!, signal),
    enabled: Boolean(userId && viewerId),
  });
}
