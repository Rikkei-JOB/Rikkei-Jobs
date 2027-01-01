import { z } from "zod";
import type { CompanyProfileFields, CreateCompanyPayload, UpdateCompanyPayload } from "@/interface/company";
import { isRichEmpty, plainTextLength } from "@/lib/rich-text";
import { introImagesSchema } from "@/schemas/image.schema";

export const COMPANY_SIZES = ["1-50", "51-200", "201-1000", "1000+"] as const;
export const LOGO_MAX_BYTES = 2 * 1024 * 1024;
export const MAX_COMPANY_DESCRIPTION_LENGTH = 3000;
/** Trần cứng cho chuỗi HTML thô (khớp RichTextRules.MAX_RAW_LENGTH ở backend). */
const MAX_RAW_HTML_LENGTH = 50_000;

export const companyProfileSchema = z.object({
  name: z.string().trim().min(1, "Vui lòng nhập tên công ty").max(255, "Tên công ty tối đa 255 ký tự"),
  industry: z.string().trim().max(100, "Ngành tối đa 100 ký tự"),
  size: z.union([z.literal(""), z.enum(COMPANY_SIZES)]),
  address: z.string().trim().max(255, "Địa chỉ tối đa 255 ký tự"),
  city: z.string().trim().max(100, "Thành phố tối đa 100 ký tự"),
  website: z
    .string()
    .trim()
    .max(255, "Website tối đa 255 ký tự")
    .refine((v) => v === "" || /^https?:\/\/\S+$/.test(v), "Website phải bắt đầu bằng http:// hoặc https://"),
  description: z
    .string()
    .refine(
      (v) => v.length <= MAX_RAW_HTML_LENGTH && plainTextLength(v) <= MAX_COMPANY_DESCRIPTION_LENGTH,
      `Tối đa ${MAX_COMPANY_DESCRIPTION_LENGTH} ký tự`,
    ),
  images: introImagesSchema,
});
export type CompanyProfileValues = z.infer<typeof companyProfileSchema>;

const orNull = (value: string) => {
  const trimmed = value.trim();
  return trimmed === "" ? null : trimmed;
};

/** Trường rich text rỗng về nội dung (kể cả thẻ trống hoặc `&nbsp;`) gửi null; ngược lại gửi chuỗi như có. */
const richOrNull = (value: string) => (isRichEmpty(value) ? null : value);

/** Chuỗi rỗng (sau trim) -> null để backend lưu "chưa có". */
function toProfileFields(values: Omit<CompanyProfileValues, "images">): CompanyProfileFields {
  return {
    name: values.name.trim(),
    industry: orNull(values.industry),
    size: values.size === "" ? null : values.size,
    address: orNull(values.address),
    city: orNull(values.city),
    website: orNull(values.website),
    description: richOrNull(values.description),
  };
}

export function toUpdatePayload(values: CompanyProfileValues): UpdateCompanyPayload {
  return { ...toProfileFields(values), images: [...values.images] };
}

export const TAX_CODE_MESSAGE = "Mã số thuế phải gồm 10 hoặc 13 chữ số";

/** Cán bộ tạo công ty: cùng luật với hồ sơ công ty trừ ảnh giới thiệu, thêm mã số thuế (khớp CreateCompanyRequest ở backend). */
export const createCompanySchema = companyProfileSchema.omit({ images: true }).extend({
  taxCode: z.string().trim().regex(/^(\d{10}|\d{13})$/, TAX_CODE_MESSAGE),
});
export type CreateCompanyValues = z.infer<typeof createCompanySchema>;

export function toCreatePayload(values: CreateCompanyValues): CreateCompanyPayload {
  return { ...toProfileFields(values), taxCode: values.taxCode.trim() };
}

/** Kiểm tra sơ bộ ở trình duyệt; backend vẫn kiểm tra lại. Trả message lỗi hoặc null. */
export function validateLogoFile(file: File): string | null {
  if (file.type !== "image/jpeg" && file.type !== "image/png") {
    return "Chỉ chấp nhận ảnh JPG hoặc PNG";
  }
  if (file.size > LOGO_MAX_BYTES) {
    return "Ảnh vượt quá 2MB";
  }
  return null;
}

/** Lý do khoá tài khoản HR (cán bộ nhập); backend kiểm tra lại. */
export const lockReasonSchema = z.string().trim().min(1, "Vui lòng nhập lý do khoá").max(500, "Lý do tối đa 500 ký tự");

/** Thêm tài khoản HR vào công ty. */
export const addHrSchema = z.object({
  email: z.string().trim().min(1, "Vui lòng nhập email").email("Email không hợp lệ").max(255, "Email tối đa 255 ký tự"),
  fullName: z.string().trim().min(1, "Vui lòng nhập họ tên").max(255, "Họ tên tối đa 255 ký tự"),
});
export type AddHrValues = z.infer<typeof addHrSchema>;
