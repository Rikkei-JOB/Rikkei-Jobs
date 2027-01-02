import {
  BarChart3,
  BookOpenCheck,
  Bot,
  Briefcase,
  Building2,
  ClipboardCheck,
  ClipboardList,
  CalendarDays,
  Contact,
  FileCheck2,
  FileText,
  FileWarning,
  GraduationCap,
  History,
  LayoutDashboard,
  Handshake,
  Map,
  RefreshCw,
  Scale,
  Send,
  ScrollText,
  SlidersHorizontal,
  Sparkles,
  Target,
  UserRound,
  UserSearch,
  Users,
  MailOpen,
  MessageSquareText,
  type LucideIcon,
} from "lucide-react";
import type { Role } from "@/interface/auth";

export interface MenuItem {
  label: string;
  /** Luôn bắt đầu bằng trang chủ của vai trò (ROLE_HOME), ví dụ /hr/jobs. */
  href: string;
  icon: LucideIcon;
}

/**
 * Menu theo vai trò (NT-02). Task tính năng thêm trang thật ở đúng `href` (ví dụ `app/(pages)/(app)/hr/jobs/page.tsx`);
 * khi chưa có, trang tạm "Đang phát triển" hiển thị thay.
 */
export const ROLE_MENU: Record<Role, MenuItem[]> = {
  CANDIDATE: [
    { label: "Lịch sử xem liên hệ", href: "/candidate/contact-access-logs", icon: Users },
    { label: "Hồ sơ", href: "/candidate/profile", icon: UserRound },
    { label: "CV của tôi", href: "/candidate/cvs", icon: FileText },
    { label: "Việc làm", href: "/candidate/jobs", icon: Briefcase },
    { label: "Ứng tuyển", href: "/candidate/applications", icon: Send },
    { label: "Lời mời", href: "/candidate/invitations", icon: MailOpen },
    { label: "Phỏng vấn", href: "/candidate/interviews", icon: CalendarDays },
    { label: "Phân tích kỹ năng", href: "/candidate/gap-analysis", icon: Target },
    { label: "Khoá học gợi ý", href: "/candidate/course-suggestions", icon: GraduationCap },
    { label: "Luyện phỏng vấn", href: "/candidate/interview-practice", icon: MessageSquareText },
    { label: "Tự đánh giá", href: "/candidate/self-assessment", icon: ClipboardCheck },
    { label: "So sánh năng lực", href: "/candidate/skill-comparison", icon: Scale },
    { label: "Lộ trình của tôi", href: "/candidate/learning-path", icon: Map },
    { label: "Trợ lý AI", href: "/candidate/assistant", icon: Bot },
  ],
  HR: [
    { label: "Tổng quan", href: "/hr", icon: LayoutDashboard },
    { label: "Công ty", href: "/hr/company", icon: Building2 },
    { label: "Tin tuyển dụng", href: "/hr/jobs", icon: FileText },
    { label: "Hồ sơ ứng tuyển", href: "/hr/recruitment", icon: UserSearch },
    { label: "Lịch phỏng vấn", href: "/hr/interviews", icon: CalendarDays },
    { label: "Báo cáo tuyển dụng", href: "/hr/recruitment-report", icon: BarChart3 },
    { label: "Thực tập sinh", href: "/hr/interns", icon: GraduationCap },
  ],
  MENTOR: [
    { label: "Tổng quan", href: "/mentor", icon: LayoutDashboard },
    { label: "Phiếu đánh giá", href: "/mentor/evaluations", icon: ClipboardList },
  ],
  STAFF: [
    { label: "Tổng quan", href: "/staff", icon: LayoutDashboard },
    { label: "Duyệt hồ sơ", href: "/staff/profile-reviews", icon: Users },
    { label: "Duyệt JD", href: "/staff/jobs", icon: FileCheck2 },
    // UT-03: icon riêng để không trùng "Duyệt hồ sơ" trên rail của cán bộ.
    { label: "Mở liên hệ", href: "/staff/contact-requests", icon: Contact },
    { label: "Nhật ký liên hệ", href: "/staff/contact-access-logs", icon: History },
    { label: "Đơn ứng tuyển", href: "/staff/applications", icon: UserSearch },
    { label: "Bảng tuyển dụng", href: "/staff/recruitment-board", icon: Briefcase },
    { label: "Doanh nghiệp", href: "/staff/companies", icon: Building2 },
    { label: "Duyệt doanh nghiệp", href: "/staff/employers", icon: FileCheck2 },
    { label: "Ghép thực tập", href: "/staff/internship-placements", icon: Handshake },
    { label: "Đào tạo bổ sung", href: "/staff/upskilling", icon: BookOpenCheck },
    { label: "Đồng bộ dữ liệu", href: "/staff/sync", icon: RefreshCw },
    { label: "Báo cáo", href: "/staff/reports", icon: BarChart3 },
    { label: "Báo cáo tuyển dụng", href: "/staff/recruitment-report", icon: BarChart3 },
  ],
  ADMIN: [
    { label: "Tổng quan", href: "/admin", icon: LayoutDashboard },
    { label: "Tài khoản", href: "/admin/users", icon: Users },
    { label: "Duyệt doanh nghiệp", href: "/admin/employers", icon: FileCheck2 },
    { label: "Đơn ứng tuyển", href: "/admin/applications", icon: UserSearch },
    { label: "Kỹ năng", href: "/admin/skills", icon: Sparkles },
    { label: "Trọng số điểm", href: "/admin/score-weights", icon: Scale },
    { label: "Mẫu phiếu đánh giá", href: "/admin/evaluation-templates", icon: ClipboardList },
    { label: "Báo dữ liệu sai", href: "/admin/data-reports", icon: FileWarning },
    { label: "Lịch sử thay đổi", href: "/admin/change-logs", icon: History },
    { label: "Google OAuth", href: "/admin/google-oauth", icon: SlidersHorizontal },
    { label: "Cấu hình AI", href: "/admin/ai-config", icon: SlidersHorizontal },
    { label: "Nhật ký AI", href: "/admin/ai-logs", icon: ScrollText },
  ],
};

/** Mục menu đang mở (khớp đúng hoặc là trang con của nó). */
export function findMenuItem(role: Role, pathname: string): MenuItem | undefined {
  return ROLE_MENU[role].find((item) => pathname === item.href || pathname.startsWith(`${item.href}/`));
}

export interface NavGroup {
  label: string;
  items: MenuItem[];
}

const pick = (role: Role, ...hrefs: string[]): MenuItem[] =>
  hrefs.map((href) => ROLE_MENU[role].find((item) => item.href === href)!);

/** Nhóm menu: cán bộ (rail icon, ngăn cách theo nhóm) và quản trị (sidebar có tiêu đề nhóm). */
export const ROLE_NAV_GROUPS: Partial<Record<Role, NavGroup[]>> = {
  STAFF: [
    { label: "Tổng quan", items: pick("STAFF", "/staff") },
    { label: "Duyệt", items: pick("STAFF", "/staff/profile-reviews", "/staff/jobs", "/staff/contact-requests", "/staff/employers") },
    // UI-03: gom ba mục tuyển dụng vào một nhóm để menu ngang vừa màn laptop từ 1200px.
    { label: "Tuyển dụng", items: pick("STAFF", "/staff/recruitment-board", "/staff/applications", "/staff/recruitment-report") },
    { label: "Doanh nghiệp", items: pick("STAFF", "/staff/companies") },
    { label: "Thực tập & đào tạo", items: pick("STAFF", "/staff/internship-placements", "/staff/upskilling") },
    { label: "Hệ thống", items: pick("STAFF", "/staff/sync", "/staff/reports", "/staff/contact-access-logs") },
  ],
  // Nhóm mục ở sidebar quản trị (AdminShell).
  ADMIN: [
    { label: "Tổng quan", items: pick("ADMIN", "/admin") },
    { label: "Người dùng", items: pick("ADMIN", "/admin/users") },
    { label: "Kiểm duyệt", items: pick("ADMIN", "/admin/employers", "/admin/applications") },
    { label: "Danh mục", items: pick("ADMIN", "/admin/skills", "/admin/score-weights", "/admin/evaluation-templates") },
    { label: "Dữ liệu", items: pick("ADMIN", "/admin/data-reports", "/admin/change-logs") },
    { label: "Tích hợp", items: pick("ADMIN", "/admin/google-oauth") },
    { label: "Trợ lý AI", items: pick("ADMIN", "/admin/ai-config", "/admin/ai-logs") },
  ],
};
