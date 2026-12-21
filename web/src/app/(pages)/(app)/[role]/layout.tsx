import type { ReactNode } from "react";
import { ROLE_HOME } from "@/config/roles";

/**
 * NT-09: `[role]` bắt mọi đường dẫn một đoạn (ví dụ /khong-ton-tai). Layout (app) là client component và chỉ hiện trang con
 * sau khi biết người dùng, nên `notFound()` trong trang không chạy lúc server dựng HTML và URL lạ trả 200.
 * Khai báo trước 5 vai trò và tắt dynamicParams: đường dẫn khác bị chặn ngay khi định tuyến, trả 404 thật
 * cùng trang "Không tìm thấy trang", kể cả khi chưa đăng nhập.
 */
export const dynamicParams = false;

export function generateStaticParams() {
  return Object.values(ROLE_HOME).map((home) => ({ role: home.slice(1) }));
}

export default function RoleSegmentLayout({ children }: { children: ReactNode }) {
  return children;
}
