import type { MatchSkill } from "@/interface/hr-application";

/**
 * DN-03: một ứng viên trên màn tìm kiếm của HR.
 *
 * Không có email hay số điện thoại — UT-03 cấm backend trả các trường đó cho HR.
 * `invitableReason` là NOT_ACCEPTING cho mọi lý do thuộc về ứng viên (chặn công ty, tạm nghỉ, lệch cấp độ,
 * đầy hộp lời mời, đang trong 30 ngày nguội); giao diện không được đoán thêm là lý do nào.
 */
export interface CandidateCard {
  userId: string;
  fullName: string | null;
  avatarUrl: string | null;
  headline: string | null;
  program: string | null;
  className: string | null;
  matchScore: number;
  belowMinimum: boolean;
  met: MatchSkill[];
  missing: MatchSkill[];
  shortlisted: boolean;
  invited: boolean;
  applied: boolean;
  invitable: boolean;
  invitableReason: InvitableReason | null;
}

export type InvitableReason =
  | "LOW_MATCH"
  | "UNKNOWN"
  | "QUOTA_FULL"
  | "NOT_ACCEPTING"
  | "ALREADY_INVITED"
  | "ALREADY_APPLIED";

export interface CandidateSearchResult {
  items: CandidateCard[];
  total: number;
  page: number;
  size: number;
  /** Không còn dùng từ NT-16 (đọc từ bộ đệm có phân trang, không có trần ứng viên); backend luôn trả false. */
  truncated: boolean;
  /** JD chưa có kỹ năng nào nên mọi điểm đều bằng 0. */
  noSkills: boolean;
}

export interface CandidateSearchParams {
  minScore?: number;
  skillIds?: string[];
  /** NT-16: tìm theo tên hoặc headline, không phân biệt hoa thường và dấu. */
  q?: string;
  page?: number;
  size?: number;
}

export interface InviteCreated {
  invitationId: string;
  status: string;
}

export interface JobApplicationStatsItem {
  jobId: string;
  title: string;
  status: string;
  deadline: string | null;
  counts: Record<string, number>;
  invitedCount: number;
  appliedFromInviteCount: number;
  totalApplications: number;
}

export interface JobApplicationStats {
  items: JobApplicationStatsItem[];
}
