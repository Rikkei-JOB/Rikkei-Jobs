import { api } from "@/services/api";
import type { CompositeIndex, Skill, SkillBadge, SkillProfileItem } from "@/interface/skill";

export const skillService = {
  async getCatalog(): Promise<Skill[]> {
    return (await api.get<Skill[]>("/skills")).data;
  },

  async saveSelfSkills(skills: { skillId: string; selfScore: number }[]): Promise<SkillProfileItem[]> {
    return (await api.put<SkillProfileItem[]>("/profiles/me/self-skills", skills)).data;
  },

  async getOwnSkills(): Promise<SkillProfileItem[]> {
    const { data } = await api.get<SkillProfileItem[]>("/profiles/me/skills");
    return data;
  },

  async getProfileSkills(userId: string): Promise<SkillProfileItem[]> {
    const { data } = await api.get<SkillProfileItem[]>(`/profiles/${userId}/skills`);
    return data;
  },

  async recomputeSkills(): Promise<SkillProfileItem[]> {
    const { data } = await api.post<SkillProfileItem[]>("/profiles/me/skills/recompute");
    return data;
  },

  /** Đọc chỉ số năng lực chung; trả null khi thân phản hồi không phải đối tượng hợp lệ (ví dụ mock e2e trả []). */
  async getComposite(userId?: string): Promise<CompositeIndex | null> {
    const { data } = await api.get<unknown>(`/profiles/${userId ?? "me"}/composite`);
    if (
      typeof data === "object" &&
      data !== null &&
      !Array.isArray(data) &&
      "score" in data &&
      (typeof data.score === "number" || data.score === null)
    ) {
      return data as CompositeIndex;
    }
    return null;
  },

  /** Đọc danh sách huy hiệu đang hiệu lực; trả mảng rỗng khi thân phản hồi không phải mảng. */
  async getBadges(userId?: string): Promise<SkillBadge[]> {
    const { data } = await api.get<unknown>(`/profiles/${userId ?? "me"}/badges`);
    return Array.isArray(data) ? (data as SkillBadge[]) : [];
  },
};

