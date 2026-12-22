import axios, { type AxiosResponse } from "axios";
import { env } from "@/config/env";
import { useAuthStore } from "@/hooks/use-auth-store";
import { isProxyUnavailable, useApiConnection } from "@/hooks/use-api-connection";
import type { ApiErrorBody } from "@/interface/auth";
import { rememberNextPath } from "@/helper/next-path";

/** Lỗi đã chuẩn hoá từ response lỗi của backend: { code, message, errors }. */
export class ApiError extends Error {
  constructor(
    public status: number,
    public code: string | undefined,
    message: string,
    public errors?: unknown,
  ) {
    super(message);
    this.name = "ApiError";
  }
}

/** Các endpoint đăng nhập công khai: KHÔNG gắn bearer. Token cũ của tài khoản đã bị khoá (401 ACCOUNT_DISABLED)
 *  sẽ làm hỏng cả việc đăng nhập bằng tài khoản khác. */
const NO_BEARER_PATHS = ["/auth/register-hr", "/auth/google", "/auth/login", "/auth/sso", "/auth/demo/sso", "/auth/forgot-password", "/auth/reset-password"];

/** Các endpoint tự xử lý 401 (sai mật khẩu, vé hết hạn...), không được coi là "phiên hết hạn" để đá về /login.
 *  Gồm cả endpoint đọc công khai (/public/, /profile/public/): chúng NHẬN bearer khi có để cá nhân hoá kết quả
 *  (ví dụ điểm khớp matchScore của /public/jobs), nhưng backend bỏ qua token không hợp lệ/hết hạn và vẫn phục vụ
 *  như khách, nên 401 ở đây không phải phiên hết hạn. */
const SELF_HANDLED_401_PATHS = [...NO_BEARER_PATHS, "/profile/public/", "/public/"];

export const NETWORK_MESSAGE = "Không kết nối được máy chủ. Vui lòng kiểm tra mạng và thử lại.";

/** Phiên hết hạn thì về /login, chưa đổi mật khẩu bắt buộc thì về /change-password. authorization: header của request bị lỗi. */
export function handleSessionError(error: ApiError, authorization: unknown) {
  // A delayed response from a previous login must not invalidate the new session.
  const currentToken = useAuthStore.getState().token;
  const belongsToCurrentSession = Boolean(currentToken) && authorization === `Bearer ${currentToken}`;
  if (typeof window === "undefined" || !belongsToCurrentSession) return;
  if (error.status === 401) {
    rememberNextPath(window.location.pathname);
    useAuthStore.getState().clear();
    // Điều hướng cứng (tải lại trang) để xoá sạch trạng thái của phiên đã hết hạn.
    // eslint-disable-next-line @next/next/no-location-assign-relative-destination
    window.location.assign("/login");
  } else if (error.status === 403 && error.code === "MUST_CHANGE_PASSWORD") {
    rememberNextPath(window.location.pathname);
    useAuthStore.getState().setMustChangePassword(true);
    if (window.location.pathname !== "/change-password") {
      // eslint-disable-next-line @next/next/no-location-assign-relative-destination
      window.location.assign("/change-password");
    }
  }
}

export const api = axios.create({
  baseURL: env.apiUrl,
  headers: { "Content-Type": "application/json" },
  timeout: 15000,
});

api.interceptors.request.use((config) => {
  const token = useAuthStore.getState().token;
  if (typeof window !== "undefined" && location.protocol === "https:" &&
      new URL(env.apiUrl, location.href).origin === location.origin &&
      config.url?.startsWith("/auth/")) {
    config.headers.set("X-Web-Session", "1");
  }
  // Không gắn bearer cho các endpoint đăng nhập công khai (xem NO_BEARER_PATHS). Các endpoint đọc công khai
  // (/public/) vẫn được gắn bearer khi có để backend tính điểm khớp cho ứng viên.
  const skipBearer = NO_BEARER_PATHS.some((path) => (config.url ?? "").startsWith(path));
  if (token && !skipBearer) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

api.interceptors.response.use(
  (response) => {
    useApiConnection.getState().markReachable();
    return response;
  },
  (error) => {
    if (!axios.isAxiosError(error)) {
      return Promise.reject(error);
    }
    if (!error.response) {
      // NT-09: báo cho thanh "Mất kết nối" (ApiConnectionBanner). Request bị huỷ (đổi trang, gõ tìm kiếm)
      // không nói gì về kết nối nên bỏ qua.
      if (!axios.isCancel(error)) {
        useApiConnection.getState().markUnreachable();
      }
      return Promise.reject(
        new ApiError(0, "NETWORK_ERROR", NETWORK_MESSAGE),
      );
    }

    const { status, data } = error.response as AxiosResponse<ApiErrorBody | undefined>;
    if (isProxyUnavailable(status)) {
      useApiConnection.getState().markUnreachable();
    } else {
      useApiConnection.getState().markReachable();
    }
    const apiError = new ApiError(status, data?.code, data?.message ?? "Đã có lỗi xảy ra. Vui lòng thử lại.", data?.errors);
    const url = error.config?.url ?? "";
    const isSelfHandled401 = SELF_HANDLED_401_PATHS.some((path) => url.startsWith(path));

    if (!(status === 401 && isSelfHandled401)) handleSessionError(apiError, error.config?.headers?.get("Authorization"));
    return Promise.reject(apiError);
  },
);

export function getErrorMessage(error: unknown, fallback = "Đã có lỗi xảy ra. Vui lòng thử lại."): string {
  return error instanceof ApiError ? error.message : fallback;
}
