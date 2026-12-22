"use client";

import { useEffect, useId, useRef, useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Download, Eye } from "lucide-react";
import { CvPdfPreview } from "@/app/components/cv/cv-pdf-preview";
import { Button } from "@/app/components/ui/button";
import { useAuthStore } from "@/hooks/use-auth-store";
import { getErrorMessage } from "@/services/api";
import { hrApplicationService } from "@/services/hr-application.service";

export function SubmittedCv({ applicationId }: { applicationId: string }) {
  const token = useAuthStore(state => state.token);
  if (!token) return null;
  return <CvActions key={`${applicationId}:${token}`} applicationId={applicationId} token={token} />;
}

function CvActions({ applicationId, token }: { applicationId: string; token: string }) {
  const [previewOpen, setPreviewOpen] = useState(false);
  const [downloading, setDownloading] = useState(false);
  const [downloadError, setDownloadError] = useState("");
  const downloadRequest = useRef<AbortController>(null);
  const previewId = useId();
  const privacyId = useId();
  useEffect(() => () => downloadRequest.current?.abort(), []);

  async function download() {
    if (downloadRequest.current) return;
    const request = new AbortController();
    downloadRequest.current = request;
    setDownloading(true);
    setDownloadError("");
    try {
      const blob = await hrApplicationService.downloadCv(applicationId, request.signal);
      if (request.signal.aborted || useAuthStore.getState().token !== token) return;
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = `cv-da-nop-${applicationId}.pdf`;
      link.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (reason) {
      if (!request.signal.aborted) setDownloadError(getErrorMessage(reason, "Không tải được CV. Vui lòng thử lại."));
    } finally {
      downloadRequest.current = null;
      if (!request.signal.aborted) setDownloading(false);
    }
  }

  return <div className="mt-4 space-y-3">
    <p id={privacyId} className="text-sm text-muted-foreground">
      CV có thể chứa thông tin liên hệ do ứng viên cung cấp. Lượt xem hoặc tải CV không xuất hiện trong nhật ký xem liên hệ.
    </p>
    <div className="flex flex-wrap gap-2">
      <Button type="button" className="min-h-11 gap-2" aria-expanded={previewOpen} aria-controls={previewId}
        aria-describedby={privacyId} onClick={() => setPreviewOpen(open => !open)}>
        <Eye size={18} aria-hidden="true" />{previewOpen ? "Ẩn bản xem trước" : "Xem trước CV"}
      </Button>
      <Button type="button" variant="outline" className="min-h-11 gap-2" aria-describedby={privacyId} disabled={downloading} onClick={() => void download()}>
        <Download size={18} aria-hidden="true" />{downloading ? "Đang tải CV…" : "Tải CV đã nộp"}
      </Button>
    </div>
    {downloadError && <p role="alert" className="text-sm text-destructive">{downloadError}</p>}
    <div id={previewId} hidden={!previewOpen}>
      {previewOpen && <SubmittedCvPreview applicationId={applicationId} token={token} />}
    </div>
  </div>;
}

function SubmittedCvPreview({ applicationId, token }: { applicationId: string; token: string }) {
  const pdf = useQuery({
    queryKey: ["submitted-cv-preview", token, applicationId],
    queryFn: ({ signal }) => hrApplicationService.downloadCv(applicationId, signal),
    gcTime: 0,
    staleTime: Infinity,
    retry: false,
  });
  if (pdf.isFetching) return <p role="status" className="text-sm text-muted-foreground">Đang tải bản xem trước…</p>;
  if (pdf.isError) return <div className="space-y-2">
    <p role="alert" className="text-sm text-destructive">{getErrorMessage(pdf.error, "Không tải được bản xem trước CV.")}</p>
    <Button type="button" variant="outline" className="min-h-11" onClick={() => void pdf.refetch()}>Thử tải lại bản xem trước</Button>
  </div>;
  if (!pdf.data) return null;
  return <section tabIndex={0} aria-label="Khung xem CV đã nộp"
    className="max-h-[65vh] overflow-auto rounded-lg border bg-muted p-2 focus-visible:ring-2 focus-visible:ring-ring">
    <CvPdfPreview blob={pdf.data} label="Bản xem trước PDF của CV đã nộp"
      className="grid gap-2" errorMessage="Không hiển thị được bản xem trước. Bạn có thể tải CV để mở tệp PDF." />
  </section>;
}
