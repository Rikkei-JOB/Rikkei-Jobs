"use client";
import { useState } from "react";
import { useQuery } from "@tanstack/react-query";
import { Dialog } from "@base-ui/react/dialog";
import { X } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import {
  Tabs,
  TabsList,
  TabsTrigger,
  TabsContent,
} from "@/app/components/ui/tabs";
import { InterviewRounds } from "@/app/components/recruitment/interview-rounds";
import { OfferPanel } from "@/app/components/recruitment/offer-panel";
import { ApplicationHistory } from "@/app/components/applications/application-history";
import { ApplicationStatusBadge } from "@/app/components/applications/application-status-badge";
import { hrApplicationService } from "@/services/hr-application.service";
import { getErrorMessage } from "@/services/api";
export function BoardDrawer({
  id,
  jobId,
  token,
  readOnly,
  initialTab,
  onClose,
  onChanged,
}: {
  id: string;
  jobId: string;
  token: string | null;
  readOnly: boolean;
  initialTab: string;
  onClose(): void;
  onChanged(): void;
}) {
  const [tab, setTab] = useState(initialTab),
    [busy, setBusy] = useState(false),
    [error, setError] = useState("");
  const detail = useQuery({
    queryKey: ["board-detail", token, jobId, id],
    queryFn: async ({ signal }) => {
      const result = await hrApplicationService.detail(id, signal);
      if (result.jobId !== jobId)
        throw new Error("Hồ sơ không thuộc tin tuyển dụng đang mở.");
      return result;
    },
    retry: false,
  });
  const application = detail.data;
  function changed() {
    void detail.refetch();
    onChanged();
  }
  async function download() {
    setBusy(true);
    setError("");
    try {
      const blob = await hrApplicationService.downloadCv(id);
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url;
      link.download = `cv-${id}.pdf`;
      link.click();
      setTimeout(() => URL.revokeObjectURL(url), 1000);
    } catch (reason) {
      setError(getErrorMessage(reason));
    } finally {
      setBusy(false);
    }
  }
  return (
    <Dialog.Root
      open
      onOpenChange={(open) => {
        if (!open && !busy) onClose();
      }}
    >
      <Dialog.Portal>
        <Dialog.Backdrop className="utb-backdrop" />
        <Dialog.Popup className="utb-drawer">
          <header>
            <div>
              <Dialog.Title>
                {application?.candidate.fullName ?? "Hồ sơ ứng tuyển"}
              </Dialog.Title>
              <Dialog.Description>
                Chi tiết hồ sơ của tin tuyển dụng đang mở
              </Dialog.Description>
            </div>
            <Dialog.Close
              render={<Button variant="ghost" aria-label="Đóng hồ sơ" />}
              disabled={busy}
            >
              <X />
            </Dialog.Close>
          </header>
          <div className="utb-drawer-body">
            {detail.isPending && <p role="status">Đang tải hồ sơ…</p>}
            {detail.error && (
              <p role="alert">
                {detail.error instanceof Error
                  ? detail.error.message
                  : getErrorMessage(detail.error)}
                <Button onClick={() => void detail.refetch()}>Thử lại</Button>
              </p>
            )}
            {error && <p role="alert">{error}</p>}
            {application && (
              <>
                <ApplicationStatusBadge status={application.status} />
                <Tabs value={tab} onValueChange={(v) => { if (!busy) setTab(String(v)); }}>
                  <TabsList aria-label="Nội dung hồ sơ">
                    <TabsTrigger value="profile" disabled={busy}>Hồ sơ</TabsTrigger>
                    <TabsTrigger value="interviews" disabled={busy}>Phỏng vấn</TabsTrigger>
                    <TabsTrigger value="offer" disabled={busy}>Offer</TabsTrigger>
                    <TabsTrigger value="history" disabled={busy}>Lịch sử</TabsTrigger>
                  </TabsList>
                  <TabsContent value="profile">
                    <h2 className="text-xl font-semibold">
                      CV và thư giới thiệu
                    </h2>
                    <Button
                      variant="outline"
                      disabled={busy}
                      onClick={download}
                    >
                      Tải CV đã nộp
                    </Button>
                    <p className="mt-4 whitespace-pre-wrap break-words">
                      {application.coverLetter ||
                        "Ứng viên chưa gửi thư giới thiệu."}
                    </p>
                  </TabsContent>
                  <TabsContent value="interviews" keepMounted>
                    <InterviewRounds
                      application={application}
                      readOnly={readOnly}
                      onBusyChange={setBusy}
                      onChanged={changed}
                    />
                  </TabsContent>
                  <TabsContent value="offer" keepMounted>
                    <OfferPanel
                      application={application}
                      readOnly={readOnly}
                      onBusyChange={setBusy}
                      onChanged={changed}
                    />
                  </TabsContent>
                  <TabsContent value="history">
                    <ApplicationHistory items={application.history} />
                  </TabsContent>
                </Tabs>
              </>
            )}
          </div>
        </Dialog.Popup>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
