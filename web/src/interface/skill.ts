export type SkillSource = "LMS" | "EXAM" | "INTERNSHIP" | "MENTOR" | "SELF";

export type SkillLevel = "BASIC" | "FAIR" | "GOOD" | "EXCELLENT" | null;

export interface Skill {
  id: string;
  code: string;
  name: string;
  group: string;
  /** false: kỹ năng đã tắt (NT-12), không chọn mới được nhưng dữ liệu cũ vẫn hiện. */
  active: boolean;
}

export interface SkillEvidence {
  /** Dùng khi ứng viên báo dữ liệu sai (NT-12). */
  id: string;
  source: SkillSource;
  title: string;
  score: number;
  recordedAt: string;
  verified: boolean;
}

/** Đóng góp của từng nguồn vào điểm kỹ năng xác thực (DG-03). */
export interface SourceContribution {
  source: SkillSource;
  score: number;
  weight: number;
  /** Phần đóng góp theo điểm: score×weight/Σweight, thang 0–100. */
  share: number;
}

/** Điểm admin chỉnh tay đang hiệu lực cho kỹ năng (DG-03). */
export interface ManualScore {
  score: number;
  /** Chỉ chủ hồ sơ và ADMIN nhận lý do; người xem công khai khác nhận null. */
  reason: string | null;
  createdAt: string;
}

export interface SkillProfileItem {
  skill: Skill;
  verifiedScore: number | null;
  selfScore: number | null;
  level: SkillLevel;
  evidences: SkillEvidence[];
  sources?: SourceContribution[];
  manual?: ManualScore | null;
}

export type CompositeReason = "NO_TARGET" | "JOB_TARGET" | "NO_SKILLS";

/** Chỉ số năng lực chung theo vị trí mục tiêu của ứng viên (DG-03). */
export interface CompositeIndex {
  score: number | null;
  level: SkillLevel;
  targetName: string | null;
  reason: CompositeReason | null;
  unavailable: boolean;
}

/** Huy hiệu năng lực đã xác thực của ứng viên (DG-03). */
export interface SkillBadge {
  badgeId: string;
  code: string;
  name: string;
  icon: string | null;
  condition: string;
  grantedAt: string;
  revokedAt: string | null;
}

