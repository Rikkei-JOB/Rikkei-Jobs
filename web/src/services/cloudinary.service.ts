/**
 * Ký upload qua backend (`api`) và tải ảnh trực tiếp lên Cloudinary bằng `fetch`.
 * Không dùng axios `api` để gọi Cloudinary vì instance đó tự gắn Bearer token của hệ thống
 * (khiến Cloudinary từ chối CORS/401) và bật banner "Mất kết nối tới máy chủ" khi lỗi mạng.
 */
import { api } from "@/services/api";
import type { CloudinarySignature } from "@/interface/company";
import { CLOUDINARY_IMAGE_URL } from "@/schemas/image.schema";

export const CLOUDINARY_UPLOAD_FAILED = "Không tải được ảnh lên, vui lòng thử lại";

export const cloudinaryService = {
  /** Xin chữ ký upload tạm từ company-service; giữ nguyên ApiError để caller xử lý. */
  sign: async (): Promise<CloudinarySignature> =>
    (await api.post<CloudinarySignature>("/companies/images/sign")).data,

  /** Upload tệp trực tiếp lên Cloudinary và trả về `secure_url`. */
  upload: async (file: File, sign: CloudinarySignature, signal?: AbortSignal): Promise<string> => {
    const form = new FormData();
    form.append("file", file);
    form.append("api_key", sign.apiKey);
    form.append("timestamp", String(sign.timestamp));
    form.append("signature", sign.signature);
    form.append("folder", sign.folder);
    form.append("allowed_formats", sign.allowedFormats);

    try {
      const res = await fetch(
        `https://api.cloudinary.com/v1_1/${encodeURIComponent(sign.cloudName)}/image/upload`,
        { method: "POST", body: form, signal },
      );
      if (!res.ok) {
        throw new Error(CLOUDINARY_UPLOAD_FAILED);
      }
      const data: unknown = await res.json();
      const secureUrl =
        typeof data === "object" && data !== null && "secure_url" in data
          ? (data as { secure_url?: unknown }).secure_url
          : undefined;
      if (typeof secureUrl !== "string" || !CLOUDINARY_IMAGE_URL.test(secureUrl)) {
        throw new Error(CLOUDINARY_UPLOAD_FAILED);
      }
      return secureUrl;
    } catch (error) {
      if (error instanceof DOMException && error.name === "AbortError") {
        throw error;
      }
      throw new Error(CLOUDINARY_UPLOAD_FAILED);
    }
  },
};
