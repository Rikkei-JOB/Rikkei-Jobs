/** DN-03: lời mời ứng tuyển như ứng viên thấy. Không có trường nào nhận diện người gửi. */
export interface Invitation {
  id: string;
  jobId: string;
  jobTitle: string;
  companyName: string;
  jobLevel: string | null;
  jobDeadline: string | null;
  message: string;
  matchScore: number;
  status: "SENT" | "APPLIED" | "DECLINED";
  /** Suy ra từ hạn nộp theo giờ Việt Nam; lời mời hết hạn vẫn hiện nhưng không ứng tuyển được. */
  expired: boolean;
  createdAt: string;
  respondedAt: string | null;
  applyHref: string;
}

export interface InvitationFeed {
  items: Invitation[];
  total: number;
  page: number;
  size: number;
  /** Số lời mời đang chờ; hộp đầy thì hệ thống tự chặn lời mời mới. */
  pendingCount: number;
}

export interface BlockedCompany {
  companyId: string;
  companyName: string;
  createdAt: string;
}

export interface InvitationPrefs {
  /** Tạm nghỉ nhận lời mời, tự hết hạn. Tối đa 90 ngày. */
  pausedUntil: string | null;
  /** Rỗng nghĩa là nhận mọi cấp độ. */
  levels: string[];
  blockedCompanies: BlockedCompany[];
}

export const JOB_LEVELS = ["INTERN", "FRESHER", "JUNIOR", "MIDDLE", "SENIOR"] as const;
