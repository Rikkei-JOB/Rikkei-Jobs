"use client";

import type { ReactNode } from "react";
import { UserRound } from "lucide-react";
import { ROLE_MENU, type NavGroup } from "@/config/menu";
import { ROLE_LABEL } from "@/config/roles";
import type { User } from "@/interface/auth";
import { WorkShell, type WorkShellConfig } from "./work-shell";

// Mỗi mục Mentor là một nhóm một mục; đăng nhập qua LMS nên không có đổi mật khẩu.
const groups: NavGroup[] = ROLE_MENU.MENTOR.map(item => ({ label: item.label, items: [item] }));

const MENTOR_CONFIG: WorkShellConfig = {
  home: "/mentor",
  brandLabel: "MENTOR",
  brandAria: "Rikkei Jobs, trang chủ Mentor",
  navAria: "Menu Mentor",
  accountAria: "Tài khoản Mentor",
  openMenuAria: "Mở menu Mentor",
  closeMenuAria: "Đóng menu Mentor",
  mobileNavAria: "Menu Mentor di động",
  mobileTitle: "Không gian đánh giá",
  roleLine: ROLE_LABEL.MENTOR,
  fallbackName: ROLE_LABEL.MENTOR,
  contentId: "mentor-content",
  groups,
  accountLinks: [
    { label: "Hồ sơ cá nhân", href: "/mentor/profile", icon: UserRound },
  ],
};

export function MentorShell({ user, children, onLogout }: { user: User; children: ReactNode; onLogout(): void }) {
  return <WorkShell user={user} onLogout={onLogout} config={MENTOR_CONFIG}>{children}</WorkShell>;
}
