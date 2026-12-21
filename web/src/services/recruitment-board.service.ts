import type { ApplicationStatus } from "@/interface/application";
import type { OnboardingFilter } from "@/interface/hr-application";
import { api } from "./api";
export const BOARD_STATUSES: ApplicationStatus[] = [
  "SUBMITTED",
  "SCREENING",
  "INTERVIEW",
  "OFFER",
  "HIRED",
  "REJECTED",
];
export interface BoardCard {
  applicationId: string;
  candidateName: string;
  matchScore: number | null;
  matchComputedAt: string | null;
  matchStale: boolean;
  appliedAt: string;
  nextInterviewAt: string | null;
  onboardConfirmedAt?: string | null;
}
export interface BoardColumn {
  status: ApplicationStatus;
  count: number;
  hasMore: boolean;
  nextCursor: string | null;
  items: BoardCard[];
}
export interface RecruitmentBoard {
  jobId: string;
  jobTitle: string;
  companyId: string;
  companyName: string;
  readOnly: boolean;
  withdrawnCount: number;
  matchDataAvailable: boolean;
  columns: BoardColumn[];
}
export interface BoardFilters {
  onboarding?: OnboardingFilter;
  q?: string;
  minScore?: string;
  maxScore?: string;
  matchState?: string;
}
export const recruitmentBoardService = {
  async get(
    jobId: string,
    params: BoardFilters & { status?: ApplicationStatus; cursor?: string } = {},
    signal?: AbortSignal,
  ) {
    return (
      await api.get<RecruitmentBoard>(
        `/jobs/${encodeURIComponent(jobId)}/board`,
        { params: { ...params, limit: 30 }, signal },
      )
    ).data;
  },
  async refresh(jobId: string, cursor?: string) {
    return (
      await api.post<{
        processed: number;
        total: number;
        failedCount: number;
        nextCursor: string | null;
        done: boolean;
      }>(
        `/jobs/${encodeURIComponent(jobId)}/board/matches/refresh`,
        undefined,
        { params: { cursor, limit: 100 } },
      )
    ).data;
  },
};
