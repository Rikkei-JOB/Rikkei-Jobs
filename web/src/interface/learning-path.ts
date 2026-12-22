import type { CourseEnrollmentSummary } from "@/interface/course-suggestions";
import type { GapSkillRef, GapTarget } from "@/interface/gap-analysis";

/** Trạng thái một bước trong lộ trình học. */
export type StepStatus = "TODO" | "DOING" | "DONE";

/** Lý do một kỹ năng chưa được xếp vào bước nào của lộ trình. */
export type UncoveredReason = "NO_COURSE" | "SHARED_COURSE";

/** Trạng thái của lộ trình: đang dùng hoặc đã lưu trữ. */
export type LearningPathStatus = "ACTIVE" | "ARCHIVED";

/** Khoá học được chọn cho một bước. */
export interface PathCourse {
  lmsCourseId: string;
  name: string;
  lessonHint: string | null;
}

/** Một bước của lộ trình học. */
export interface PathStep {
  order: number;
  skill: GapSkillRef;
  mandatory: boolean;
  course: PathCourse;
  status: StepStatus;
  doneAt: string | null;
  enrollment: CourseEnrollmentSummary | null;
}

/** Tiến độ hoàn thành của lộ trình. */
export interface PathProgress {
  done: number;
  total: number;
  percent: number;
}

/** Mức sẵn sàng với mục tiêu: lúc bắt đầu và hiện tại. */
export interface PathReadiness {
  atStart: number;
  current: number | null;
}

/** Điểm một kỹ năng trên biểu đồ radar (hiện tại so với yêu cầu). */
export interface RadarSkill {
  skill: GapSkillRef;
  current: number;
  required: number;
}

/** Kỹ năng chưa được phủ bởi bước nào, kèm lý do. */
export interface UncoveredSkill {
  skill: GapSkillRef;
  reason: UncoveredReason;
}

/** Lộ trình học của ứng viên (GET/POST /me/learning-path). */
export interface LearningPath {
  id: string;
  status: LearningPathStatus;
  target: GapTarget;
  createdAt: string;
  progress: PathProgress;
  readiness: PathReadiness;
  steps: PathStep[];
  uncovered: UncoveredSkill[];
  radar: RadarSkill[] | null;
  synced: boolean | null;
}

/** Một lộ trình đã lưu trữ trong lịch sử. */
export interface LearningPathHistoryItem {
  id: string;
  target: GapTarget;
  createdAt: string;
  archivedAt: string;
  readinessAtStart: number;
  progress: PathProgress;
}

/** Lịch sử các lộ trình đã lưu trữ (GET /me/learning-path/history). */
export interface LearningPathHistory {
  items: LearningPathHistoryItem[];
}
