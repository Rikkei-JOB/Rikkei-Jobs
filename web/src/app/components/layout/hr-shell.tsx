"use client";

import type { ReactNode } from "react";
import { Building2, KeyRound } from "lucide-react";
import { ROLE_MENU, type NavGroup } from "@/config/menu";
import type { User } from "@/interface/auth";
import { WorkShell, type WorkShellConfig } from "./work-shell";

// Mỗi mục HR là một nhóm một mục; "Công ty" nằm trong menu tài khoản.
const groups: NavGroup[] = ROLE_MENU.HR.filter(item => item.href !== "/hr/company").map(item => ({ label: item.label, items: [item] }));

const HR_CONFIG: WorkShellConfig = {
  home: "/hr",
  brandLabel: "NHÀ TUYỂN DỤNG",
  brandAria: "Rikkei Jobs, trang chủ HR",
  navAria: "Menu HR",
  accountAria: "Tài khoản HR",
  openMenuAria: "Mở menu HR",
  closeMenuAria: "Đóng menu HR",
  mobileNavAria: "Menu HR di động",
  mobileTitle: "Không gian tuyển dụng",
  roleLine: "Nhà tuyển dụng · HR",
  fallbackName: "Nhà tuyển dụng",
  contentId: "hr-content",
  groups,
  accountLinks: [
    { label: "Thông tin công ty", href: "/hr/company", icon: Building2 },
    { label: "Đổi mật khẩu", href: "/change-password", icon: KeyRound },
  ],
  showCompanyLogo: true,
};

export function HrShell({ user, children, onLogout }: { user: User; children: ReactNode; onLogout(): void }) {
  return <WorkShell user={user} onLogout={onLogout} config={HR_CONFIG}>{children}</WorkShell>;
}
