import { api } from "@/services/api";
import type { Internship } from "@/interface/internship";

export const internshipService = {
  mine: async () => (await api.get<Internship[]>("/profiles/me/internships")).data,
  ofUser: async (userId: string) => (await api.get<Internship[]>(`/profiles/${userId}/internships`)).data,
};
