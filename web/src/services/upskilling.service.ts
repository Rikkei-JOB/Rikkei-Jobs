import { api, ApiError, handleSessionError } from "@/services/api";
import type { LearningPath } from "@/interface/learning-path";
import type { UpskillingFilters, UpskillingPage, UpskillingSummary } from "@/interface/upskilling";

export interface UpskillingListParams extends UpskillingFilters {
  page?: number;
  size?: number;
}

const EXPORT_FALLBACK_MESSAGE = "Không xuất được file, vui lòng thử lại";

/** Tên file dự phòng khi không đọc được Content-Disposition: upskilling-YYYYMMDD.xlsx theo ngày hiện tại. */
function fallbackFileName(): string {
  const now = new Date();
  const pad = (n: number) => String(n).padStart(2, "0");
  return `upskilling-${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}.xlsx`;
}

/** Lấy tên file từ Content-Disposition (filename*= hoặc filename="..."); không đọc được thì trả null. */
function parseFileName(header: unknown): string | null {
  if (typeof header !== "string") return null;
  let name: string | null = null;
  const star = /filename\*\s*=\s*(?:[^']*)'[^']*'([^;]+)/i.exec(header);
  if (star) {
    try {
      name = decodeURIComponent(star[1].trim());
    } catch {
      name = null;
    }
  }
  if (!name) {
    const plain = /filename\s*=\s*"?([^";]+)"?/i.exec(header);
    if (plain) name = plain[1].trim();
  }
  // Bỏ ký tự đường dẫn để tên file không thoát khỏi thư mục tải về.
  name = name?.replace(/[\\/]/g, "_") ?? null;
  return name ? name : null;
}

/**
 * Khi responseType là blob, thân lỗi cũng là Blob nên interceptor của api không đọc được message.
 * Đọc Blob ra JSON để lấy message tiếng Việt của backend; JSON hỏng thì dùng thông báo chung.
 */
async function toExportError(status: number, body: unknown, authorization: unknown): Promise<ApiError> {
  let code: string | undefined;
  let message = EXPORT_FALLBACK_MESSAGE;
  try {
    const text = body instanceof Blob ? await body.text() : "";
    const parsed = JSON.parse(text) as { code?: unknown; message?: unknown };
    if (typeof parsed.code === "string") code = parsed.code;
    if (typeof parsed.message === "string" && parsed.message.trim()) message = parsed.message;
  } catch {
    // Thân lỗi không phải JSON: giữ thông báo chung.
  }
  const error = new ApiError(status, code, message);
  // validateStatus đã chặn interceptor lỗi, nên tự xử lý phiên hết hạn / bắt đổi mật khẩu như api.ts.
  handleSessionError(error, authorization);
  return error;
}

/** Gọi các endpoint theo dõi đào tạo bổ sung của cán bộ (DT-04). */
export const upskillingService = {
  /** Danh sách ứng viên: GET /api/v1/staff/upskilling. Chỉ gửi tham số có giá trị. */
  list: async (params: UpskillingListParams, signal?: AbortSignal): Promise<UpskillingPage> => {
    const query: Record<string, string | number> = {};
    for (const key of ["courseName", "classCode", "status", "skillId"] as const) {
      const value = params[key]?.trim();
      if (value) query[key] = value;
    }
    if (params.page !== undefined) query.page = params.page;
    if (params.size !== undefined) query.size = params.size;
    const { data } = await api.get<UpskillingPage>("/staff/upskilling", { params: query, signal });
    return data;
  },

  /** Thẻ số và top kỹ năng thiếu: GET /api/v1/staff/upskilling/summary. */
  summary: async (signal?: AbortSignal): Promise<UpskillingSummary> => {
    const { data } = await api.get<UpskillingSummary>("/staff/upskilling/summary", { signal });
    return data;
  },

  /**
   * Xuất Excel: GET /api/v1/staff/upskilling/export, chỉ gửi bốn bộ lọc có giá trị (không có page/size).
   * Tải file qua thẻ <a download>; trả về tên file và số ứng viên (nếu header cho phép đọc).
   */
  download: async (filters: UpskillingFilters): Promise<{ fileName: string; rows: number | null }> => {
    const query: Record<string, string> = {};
    for (const key of ["courseName", "classCode", "status", "skillId"] as const) {
      const value = filters[key]?.trim();
      if (value) query[key] = value;
    }
    // validateStatus luôn đúng để tự đọc thân lỗi dạng Blob (interceptor của api không đọc được).
    const response = await api.get<Blob>("/staff/upskilling/export", {
      params: query,
      responseType: "blob",
      validateStatus: () => true,
    });
    if (response.status >= 400) {
      throw await toExportError(response.status, response.data, response.config.headers?.get?.("Authorization"));
    }
    const fileName = parseFileName(response.headers["content-disposition"]) ?? fallbackFileName();
    const rowsHeader = Number.parseInt(String(response.headers["x-export-rows"] ?? ""), 10);
    const rows = Number.isFinite(rowsHeader) && rowsHeader >= 0 ? rowsHeader : null;

    const url = URL.createObjectURL(response.data);
    try {
      const link = document.createElement("a");
      link.href = url;
      link.download = fileName;
      link.click();
    } finally {
      // Chờ một lúc để trình duyệt kịp bắt đầu tải rồi mới thu hồi URL.
      window.setTimeout(() => URL.revokeObjectURL(url), 1000);
    }
    return { fileName, rows };
  },

  /** Lộ trình của một ứng viên (chỉ đọc): GET /api/v1/staff/upskilling/{userId}/learning-path. */
  learningPath: async (userId: string, signal?: AbortSignal): Promise<LearningPath> => {
    const { data } = await api.get<LearningPath>(
      `/staff/upskilling/${encodeURIComponent(userId)}/learning-path`,
      { signal },
    );
    if (!data || !Array.isArray(data.steps)) {
      throw new Error("Invalid candidate learning path response");
    }
    return data;
  },
};
