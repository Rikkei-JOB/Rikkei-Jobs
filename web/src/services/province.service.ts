import { api } from "@/services/api";
import type { Province } from "@/interface/province";

/** Endpoint GET /api/v1/companies/provinces: danh sách tỉnh/thành để chọn. */
export const provinceService = {
  list: async (): Promise<Province[]> => {
    const { data } = await api.get<Province[]>("/companies/provinces");
    return Array.isArray(data) ? data : [];
  },
};
