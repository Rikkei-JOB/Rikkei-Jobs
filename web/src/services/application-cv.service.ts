import { api } from "@/services/api";
import type { CvChoice, UploadedCvChoice } from "@/interface/application";

/** Consumer adapter for HS-04. Replace with its shared CV client when that module lands. */
export async function listApplicationCvs(): Promise<CvChoice[]> {
  const { data } = await api.get<CvChoice[] | { items: CvChoice[] }>(process.env.NEXT_PUBLIC_CV_API_PATH ?? "/profile/cvs");
  const items = Array.isArray(data) ? data : data.items;
  if (!Array.isArray(items)) throw new Error("Không đọc được danh sách CV. Vui lòng thử lại.");
  return items;
}

const library = "/profile/uploaded-cvs";
export async function listUploadedCvs(): Promise<UploadedCvChoice[]> {
  const { data } = await api.get<UploadedCvChoice[]>(library);
  if (!Array.isArray(data)) throw new Error("Không đọc được thư viện CV.");
  return data;
}
export async function uploadApplicationCv(file: File): Promise<UploadedCvChoice> {
  const body = new FormData(); body.append("file", file);
  return (await api.post<UploadedCvChoice>(library, body, { headers: { "Content-Type": "multipart/form-data" } })).data;
}
export async function deleteUploadedCv(id: string): Promise<void> {
  await api.delete(`${library}/${encodeURIComponent(id)}`);
}
export async function downloadApplicationCv(id: string): Promise<Blob> {
  return (await api.get<Blob>(`/profile/cvs/${encodeURIComponent(id)}/pdf`, { responseType: "blob", timeout: 30000 })).data;
}
