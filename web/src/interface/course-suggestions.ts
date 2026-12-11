import type { GapSkillRef, GapTarget } from "@/interface/gap-analysis";

/** Bậc năng lực của kỹ năng và phạm vi cấp độ khoá học (theo docs/conventions.md). */
export type SkillLevel = "BASIC" | "FAIR" | "GOOD" | "EXCELLENT";

/** Trạng thái ghi danh một khoá học trên LMS. */
export type EnrollmentStatus = "ENROLLED" | "IN_PROGRESS" | "COMPLETED";

/** Tóm tắt bản ghi ghi danh gắn kèm trên từng khoá học gợi ý. */
export interface CourseEnrollmentSummary {
  skillId: string;
  status: EnrollmentStatus;
  progress: number;
  score: number | null;
  enrolledAt: string;
  completedAt: string | null;
}

/** Một khoá học gợi ý trên LMS cho kỹ năng còn thiếu. */
export interface CourseOption {
  lmsCourseId: string;
  name: string;
  lessonHint: string;
  levelFrom: SkillLevel;
  levelTo: SkillLevel;
  enrollment: CourseEnrollmentSummary | null;
}

/** Nhóm khoá học gợi ý cho một kỹ năng còn thiếu so với mục tiêu. */
export interface CourseSuggestionItem {
  skill: GapSkillRef;
  current: number;
  required: number;
  gap: number;
  level: SkillLevel;
  courses: CourseOption[];
}

/** Kết quả gợi ý khoá học cho mục tiêu đã lưu của ứng viên (DT-02). */
export interface CourseSuggestions {
  target: GapTarget;
  items: CourseSuggestionItem[];
}

/** Bản ghi khoá học đã ghi danh của ứng viên, kèm trạng thái đồng bộ bằng chứng kỹ năng. */
export interface EnrollmentRecord {
  id: string;
  lmsCourseId: string;
  courseName: string;
  skillId: string;
  status: EnrollmentStatus;
  progress: number;
  score: number | null;
  enrolledAt: string;
  completedAt: string | null;
  evidenceSynced: boolean;
}

/** Dữ liệu gửi lên khi ứng viên ghi danh một khoá học trên LMS cho một kỹ năng. */
export interface EnrollPayload {
  lmsCourseId: string;
  skillId: string;
}
