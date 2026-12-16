/** HS-04: CV dựng từ hồ sơ. Khớp CvDtos ở profile-service. */
export type CvSectionType = "SUMMARY" | "SKILLS" | "LANGUAGES" | "INTERNSHIP" | "PROJECTS" | "EDUCATION" | "CERTIFICATES";

export interface CvSummary {
  id: string; name: string; targetPosition: string | null; template: string; publicUrl: string;
  createdAt: string; updatedAt: string;
}

export interface CvItem {
  id: string; title: string; subtitle: string | null; period: string | null; detail: string | null;
  /** detail theo hồ sơ; khác detail khi CV này dùng mô tả dự án riêng (AI-02). */
  profileDetail: string | null;
  /** null: mục không có khái niệm xác thực (học vấn, chứng chỉ). */
  verified: boolean | null; selected: boolean;
}

export interface CvSection {
  section: CvSectionType; label: string; included: boolean;
  /** true: CV tự lấy mọi mục, kể cả mục thêm vào hồ sơ sau này. */
  allItems: boolean; text: string | null;
  /** text theo hồ sơ; khác text khi CV này dùng đoạn giới thiệu riêng (AI-02). */
  profileText: string | null; items: CvItem[];
}

export interface CvDetail extends CvSummary { sections: CvSection[] }

export interface CvPayload { name: string; targetPosition?: string | null }

export interface CvSectionPayload { section: CvSectionType; included: boolean; itemIds: string[] | null }

/** AI-02: bản nháp AI viết cho CV. Khớp AiDraftResponse ở ai-service. */
export interface CvAiDraft {
  id: string; cvId: string; section: "SUMMARY" | "PROJECT"; projectId: string | null; jobId: string | null; output: string;
  /** value: đúng đoạn chữ trong output không có trong hồ sơ. */
  warnings: { type: "SKILL" | "NUMBER"; value: string }[];
  status: "DRAFT" | "ACCEPTED" | "DISCARDED"; createdAt: string;
}

/** Huy hiệu đang hiệu lực hiển thị trên hồ sơ công khai (DG-03). */
export interface PublicBadge {
  code: string;
  name: string;
  icon: string | null;
  condition: string;
  grantedAt: string;
}

export interface PublicProfile {
  iocInternships?: import("./internship-detail").InternshipCard[];
  visible: boolean; fullName: string | null; headline: string | null; program: string | null; courseName: string | null;
  skills: { name: string; group: string; level: string | null; verifiedScore: number }[];
  internships: { name: string; role: string | null; techStack: string[]; period: string | null; description: string | null }[];
  badges?: PublicBadge[];
}
