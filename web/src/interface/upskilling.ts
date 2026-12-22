import type { GapTarget } from "@/interface/gap-analysis";

/** Trạng thái ghi danh một khoá học (DT-04). */
export type UpskillingEnrollmentStatus = "ENROLLED" | "IN_PROGRESS" | "COMPLETED";

/** Bốn bộ lọc của màn "Đào tạo bổ sung". */
export interface UpskillingFilters {
  courseName?: string;
  classCode?: string;
  status?: UpskillingEnrollmentStatus;
  skillId?: string;
}

export interface UpskillingMissingSkill {
  skillId: string;
  name: string;
  gap: number;
}

export interface UpskillingEnrollment {
  course: { lmsCourseId: string; name: string };
  progress: number;
  score: number | null;
  status: UpskillingEnrollmentStatus;
}

export interface UpskillingRow {
  candidate: { userId: string; fullName: string };
  classCode: string;
  courseName: string;
  target: GapTarget | null;
  missingSkills: UpskillingMissingSkill[];
  enrollments: UpskillingEnrollment[];
  readiness: number | null;
}

export interface UpskillingPage {
  items: UpskillingRow[];
  total: number;
  page: number;
  size: number;
}

export interface TopMissingSkill {
  skillId: string;
  name: string;
  candidateCount: number;
}

export interface UpskillingSummary {
  learningCount: number;
  completedCount: number;
  topMissingSkills: TopMissingSkill[];
}
