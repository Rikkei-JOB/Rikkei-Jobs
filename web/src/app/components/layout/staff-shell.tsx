"use client";

import type { ReactNode } from "react";
import { UserRound } from "lucide-react";
import { ROLE_NAV_GROUPS } from "@/config/menu";
import { ROLE_LABEL } from "@/config/roles";
import type { User } from "@/interface/auth";
import { WorkShell, type WorkShellConfig } from "./work-shell";

// Cán bộ đăng nhập qua LMS nên menu tài khoản không có mục đổi mật khẩu.
const STAFF_CONFIG: WorkShellConfig = {
  home: "/staff",
  brandLabel: "CÁN BỘ TUYỂN DỤNG",
  brandAria: "Rikkei Jobs, trang chủ cán bộ",
  navAria: "Menu cán bộ",
  accountAria: "Tài khoản cán bộ",
  openMenuAria: "Mở menu cán bộ",
  closeMenuAria: "Đóng menu cán bộ",
  mobileNavAria: "Menu cán bộ di động",
  mobileTitle: "Điều hướng cán bộ",
  roleLine: ROLE_LABEL.STAFF,
  fallbackName: ROLE_LABEL.STAFF,
  contentId: "staff-content",
  groups: ROLE_NAV_GROUPS.STAFF!,
  accountLinks: [
    { label: "Hồ sơ cá nhân", href: "/staff/profile", icon: UserRound },
  ],
};

export function StaffShell({ user, children, onLogout }: { user: User; children: ReactNode; onLogout(): void }) {
  return <WorkShell user={user} onLogout={onLogout} config={STAFF_CONFIG}>{children}</WorkShell>;
}
