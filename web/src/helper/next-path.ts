import { ROLE_HOME, ROLE_LANDING } from "@/config/roles";
import type { Role } from "@/interface/auth";

/**
 * Nhớ trang người dùng định mở khi chưa đăng nhập, để đăng nhập xong quay lại đúng trang.
 * Lưu ở sessionStorage (không phải query) vì luồng SSO đi qua LMS và quay về /sso-callback.
 */
const KEY = "rikkei-jobs-next-path";

const isPublicJobPath = (path: string) => /^\/jobs\/[^/]+$/.test(path);

/** Only canonical role-owned paths or public job routes. Query strings are allowed on job boards. */
function safeNextPath(path: string): boolean {
  if (!path.startsWith("/") || /[\\#\s\u0000-\u001f]/.test(path)) return false;
  try {
    const [pathname] = path.split("?", 1);
    if (/%2f|%5c/i.test(pathname)) return false;
    const decoded = decodeURIComponent(pathname);
    if (/[\\%?#\s\u0000-\u001f]/.test(decoded) || decoded.includes("//")) return false;
    const url = new URL(path, "https://local.invalid");
    if (url.origin !== "https://local.invalid" || url.pathname !== pathname) return false;
    if (pathname === "/jobs" || pathname === "/candidate/jobs") return true;
    return path === pathname && (isPublicJobPath(pathname)
      || Object.values(ROLE_HOME).some(home => pathname === home || pathname.startsWith(`${home}/`)));
  } catch { return false; }
}

export function rememberNextPath(path: string): void {
  if (!safeNextPath(path)) return;
  try {
    sessionStorage.setItem(KEY, path);
  } catch {
    // Trình duyệt chặn storage: bỏ qua, đăng nhập xong về trang chủ.
  }
}

/** Trang đã nhớ của vai trò này; ứng viên được quay lại JD công khai. Đọc xong thì xoá. */
export function pathAfterLogin(role: Role): string {
  let saved: string | null = null;
  try {
    saved = sessionStorage.getItem(KEY);
    sessionStorage.removeItem(KEY);
  } catch {
    saved = null;
  }
  const home = ROLE_HOME[role];
  if (!saved || !safeNextPath(saved)) return ROLE_LANDING[role];
  const [pathname] = saved.split("?", 1);
  return pathname === home || pathname.startsWith(`${home}/`)
    || (role === "CANDIDATE" && (pathname === "/jobs" || isPublicJobPath(pathname)))
    ? saved
    : ROLE_LANDING[role];
}
