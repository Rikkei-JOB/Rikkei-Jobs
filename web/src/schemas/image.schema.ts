import { z } from "zod";

export const MAX_INTRO_IMAGES = 8;
export const INTRO_IMAGE_MAX_BYTES = 2 * 1024 * 1024;
/** Chỉ kiểm host res.cloudinary.com tổng quát ở client; backend kiểm chặt theo đúng cloudName. */
export const CLOUDINARY_IMAGE_URL = /^https:\/\/res\.cloudinary\.com\/[^/\s]+\/image\/upload\/\S+$/;

/** Biến thể thu nhỏ cho ô 72×54 (gấp đôi cho màn hình retina). */
export const THUMB_TRANSFORM = "c_fill,w_144,h_108,f_auto,q_auto";
/** Biến thể cho lưới ảnh giới thiệu, chiều rộng tối đa 800px. */
export const GALLERY_TRANSFORM = "c_limit,w_800,f_auto,q_auto";

/** Chèn transformation của Cloudinary ngay sau `/image/upload/`; URL không phải Cloudinary thì giữ nguyên. */
export function cloudinaryVariant(url: string, transformation: string): string {
  if (!CLOUDINARY_IMAGE_URL.test(url)) return url;
  return url.replace("/image/upload/", `/image/upload/${transformation}/`);
}

/** Kiểm tra sơ bộ tệp ảnh giới thiệu ở trình duyệt; Cloudinary và backend vẫn kiểm tra lại. */
export function validateIntroImageFile(file: File): string | null {
  if (file.type !== "image/jpeg" && file.type !== "image/png") {
    return "Chỉ chấp nhận ảnh JPG hoặc PNG";
  }
  if (file.size > INTRO_IMAGE_MAX_BYTES) {
    return "Ảnh vượt quá 2MB";
  }
  return null;
}

/** Mảng URL ảnh giới thiệu (dùng chung cho hồ sơ công ty và JD); thông báo khớp CloudinaryImages ở backend. */
export const introImagesSchema = z
  .array(z.string())
  .max(MAX_INTRO_IMAGES, "Tối đa 8 ảnh")
  .refine(
    (list) => list.every((u) => CLOUDINARY_IMAGE_URL.test(u)),
    "Ảnh phải được tải lên qua chức năng thêm ảnh của hệ thống",
  )
  .refine((list) => new Set(list).size === list.length, "Ảnh bị trùng");
