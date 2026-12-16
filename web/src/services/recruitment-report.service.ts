import type { RecruitmentFilters, RecruitmentReport } from "@/interface/recruitment-report";
import { api } from "@/services/api";

const path = "/reports/recruitment";

export async function getRecruitmentReport(filters: RecruitmentFilters, signal?: AbortSignal) {
  return (await api.get<RecruitmentReport>(path, { params: filters, signal })).data;
}

export async function downloadRecruitmentReport(filters: RecruitmentFilters) {
  const { data } = await api.get<Blob>(path + "/export", { params: filters, responseType: "blob" });
  const url = URL.createObjectURL(data);
  const link = document.createElement("a");
  link.href = url;
  link.download = ["bao-cao-tuyen-dung", filters.from, filters.to].join("-") + ".xlsx";
  link.click();
  window.setTimeout(() => URL.revokeObjectURL(url), 1000);
}
