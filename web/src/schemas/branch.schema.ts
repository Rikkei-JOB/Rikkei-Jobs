import { z } from "zod";
import type { BranchPayload } from "@/interface/branch";

/** Danh sách tên trường chi nhánh để ánh xạ lỗi validation từ backend vào đúng ô nhập. */
export const BRANCH_FIELDS = ["name", "city", "address"] as const;

export const branchSchema = z.object({
  name: z.string().trim().min(1, "Vui lòng nhập tên chi nhánh").max(255, "Tên chi nhánh tối đa 255 ký tự"),
  city: z.string().trim().min(1, "Vui lòng nhập thành phố").max(100, "Thành phố tối đa 100 ký tự"),
  address: z.string().trim().min(1, "Vui lòng nhập địa chỉ").max(255, "Địa chỉ tối đa 255 ký tự"),
});
export type BranchValues = z.infer<typeof branchSchema>;

/** Cắt khoảng trắng đầu/cuối của các trường trước khi gửi lên backend. */
export function toBranchPayload(values: BranchValues): BranchPayload {
  return {
    name: values.name.trim(),
    city: values.city.trim(),
    address: values.address.trim(),
  };
}
