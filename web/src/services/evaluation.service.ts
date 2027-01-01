import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useAuthStore } from "@/hooks/use-auth-store";
import type {
  Evaluation,
  EvaluationCandidate,
  EvaluationContext,
  EvaluationDraft,
  EvaluationTask,
  EvaluationTaskList,
  EvaluationTemplate,
  ProfileEvaluationResponse,
} from "@/interface/evaluation";
import { env } from "@/config/env";
import { api } from "@/services/api";

/** Gắn viewerId vào khoá cache để đổi tài khoản trên cùng tab không đọc nhầm kết quả phân quyền cũ. */
export const evaluationKeys = {
  byProfile: (userId: string | undefined, viewerId: string | undefined) =>
    ["profiles", userId ?? null, "evaluations", viewerId ?? null] as const,
  tasks: (viewerId: string | undefined) => ["mentor", "evaluation-tasks", viewerId ?? null] as const,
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

  async listTasks(context: EvaluationContext, signal?: AbortSignal): Promise<EvaluationTaskList> {
    const { data } = await api.get<EvaluationTaskList>("/mentor/evaluation-tasks", { params: { context }, signal });
    return data;
  },

  async openTask(task: EvaluationTask, templateId: string | null): Promise<Evaluation> {
    const { context, userId, batchId, interviewRoundId } = task;
    const { data } = await api.post<Evaluation>("/mentor/evaluation-tasks", { context, userId, batchId, interviewRoundId, templateId });
    return data;
  },

  /** Hủy bản nháp: xóa phiếu nháp cùng điểm, việc trở về "Chưa làm". */
  async discardDraft(id: string): Promise<void> {
    await api.delete(`/evaluations/${encodeURIComponent(id)}`);
  },

  async cancelTask({ context, userId, batchId }: EvaluationTask, reason: string): Promise<void> {
    await api.post("/mentor/evaluation-tasks/cancel", { context, userId, batchId, reason });
  },

  async listTemplates(context: EvaluationContext, signal?: AbortSignal): Promise<EvaluationTemplate[]> {
    const { data } = await api.get<EvaluationTemplate[]>("/evaluation-templates", { params: { context }, signal });
    return data;
  },

  async get(id: string, signal?: AbortSignal): Promise<Evaluation> {
    const { data } = await api.get<Evaluation>(`/evaluations/${encodeURIComponent(id)}`, { signal });
    return data;
  },

  async save(id: string, draft: EvaluationDraft): Promise<Evaluation> {
    const { data } = await api.put<Evaluation>(`/evaluations/${encodeURIComponent(id)}`, draft);
    return data;
  },

  async submit(id: string): Promise<Evaluation> {
    const { data } = await api.post<Evaluation>(`/evaluations/${encodeURIComponent(id)}/submit`);
    return data;
  },

  async getCandidate(id: string, signal?: AbortSignal): Promise<EvaluationCandidate> {
    const { data } = await api.get<EvaluationCandidate>(`/evaluations/${encodeURIComponent(id)}/candidate`, { signal });
    return data;
  },
};

/**
 * Tên hiển thị của kỹ năng theo mã. Danh mục là API công khai; gọi không kèm token để phiếu mở từ link lms-pm
 * không bị đưa về trang đăng nhập khi trình duyệt còn token cũ. Lỗi thì form hiện mã kỹ năng.
 */
export function useSkillNames() {
  return useQuery({
    queryKey: ["skills", "names"],
    queryFn: async ({ signal }): Promise<Record<string, string>> => {
      const response = await fetch(`${env.apiUrl}/skills`, { signal });
      if (!response.ok) throw new Error("Không tải được danh mục kỹ năng");
      const skills: { code: string; name: string }[] = await response.json();
      return Object.fromEntries(skills.map((skill) => [skill.code, skill.name]));
    },
    staleTime: 5 * 60_000,
  });
}

/** Việc cần đánh giá của mentor đang đăng nhập theo bối cảnh (DG-04). */
export function useEvaluationTasks(context: EvaluationContext) {
  const viewerId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: [...evaluationKeys.tasks(viewerId), context],
    queryFn: ({ signal }) => evaluationService.listTasks(context, signal),
    enabled: Boolean(viewerId),
  });
}

/** Mở phiếu: lấy phiếu đã có hoặc tạo phiếu nháp. */
export function useOpenEvaluationTask() {
  const client = useQueryClient();
  const viewerId = useAuthStore((state) => state.user?.id);
  return useMutation({
    mutationFn: ({ task, templateId }: { task: EvaluationTask; templateId: string | null }) =>
      evaluationService.openTask(task, templateId),
    onSettled: () => client.invalidateQueries({ queryKey: evaluationKeys.tasks(viewerId) }),
  });
}

/** Hủy bản nháp (không có reason) hoặc hủy đánh giá. Chờ danh sách tải lại xong mới kết thúc. */
export function useCancelEvaluation() {
  const client = useQueryClient();
  const viewerId = useAuthStore((state) => state.user?.id);
  return useMutation({
    mutationFn: ({ task, reason }: { task: EvaluationTask; reason: string | null }) =>
      reason === null ? evaluationService.discardDraft(task.evaluationId!) : evaluationService.cancelTask(task, reason),
    onSettled: () => client.invalidateQueries({ queryKey: evaluationKeys.tasks(viewerId) }),
  });
}

export function useEvaluationCandidate(evaluationId: string) {
  const viewerId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: ["evaluations", evaluationId, "candidate", viewerId ?? null],
    queryFn: ({ signal }) => evaluationService.getCandidate(evaluationId, signal),
    enabled: Boolean(viewerId),
  });
}

/** Danh sách phiếu đánh giá đã gửi (SUBMITTED) của ứng viên. */
export function useProfileEvaluations(userId: string | undefined) {
  const viewerId = useAuthStore((state) => state.user?.id);
  return useQuery({
    queryKey: evaluationKeys.byProfile(userId, viewerId),
    queryFn: ({ signal }) => evaluationService.getProfileEvaluations(userId!, signal),
    enabled: Boolean(userId && viewerId),
  });
}
