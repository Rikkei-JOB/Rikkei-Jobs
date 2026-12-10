"use client";
import { useState } from "react";
import Link from "next/link";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { Button } from "@/app/components/ui/button";
import { Alert } from "@/app/components/ui/alert";
import { ConfirmDialog } from "@/app/components/job/confirm-dialog";
import { useCompanyGoogleConnection } from "@/hooks/use-google-meet";
import { useAuthStore } from "@/hooks/use-auth-store";
import { googleMeetService, GOOGLE_BROWSER_ATTEMPT } from "@/services/google-meet.service";
import { ApiError, getErrorMessage } from "@/services/api";
import type { GoogleConnectMode } from "@/interface/google-meet";
export function CompanyGoogleConnection() {
  const connection = useCompanyGoogleConnection();
  const [action, setAction] = useState<{ mode: GoogleConnectMode | "DISCONNECT"; version: number; email: string | null } | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  async function act(mode: GoogleConnectMode | "DISCONNECT", expectedVersion = connection.data?.version) {
    if (busy || !connection.data || expectedVersion === undefined) return;
    const session = useAuthStore.getState();
    if (!session.user?.companyId || session.user.role !== "HR") return;
    setBusy(true); setError("");
    try {
      if (mode === "DISCONNECT") {
        await googleMeetService.disconnect(expectedVersion);
        if (useAuthStore.getState().token === session.token) await connection.refetch();
      } else {
        const value = await googleMeetService.authorize(expectedVersion, mode, mode !== "CONNECT");
        const current = useAuthStore.getState();
        if (current.token !== session.token || current.user?.companyId !== session.user.companyId) throw new Error("Phiên đăng nhập đã thay đổi. Vui lòng tải lại.");
        const target = new URL(value.authorizationUrl);
        if (target.protocol !== "https:" || target.hostname !== "accounts.google.com" || target.pathname !== "/o/oauth2/v2/auth" || target.username || target.password
          || target.searchParams.get("state") !== value.state) throw new Error("Không nhận được địa chỉ cấp quyền Google hợp lệ.");
        sessionStorage.setItem(GOOGLE_BROWSER_ATTEMPT, JSON.stringify({ state: value.state, actorId: session.user.id, companyId: session.user.companyId, expiresAt: value.expiresAt }));
        window.location.assign(target.href);
      }
      setAction(null);
    } catch (cause) {
      setError(cause instanceof Error ? cause.message : getErrorMessage(cause));
      if (cause instanceof ApiError && cause.status === 409) { setAction(null); await connection.refetch(); }
    } finally { setBusy(false); }
  }
  const data = connection.data;
  const label = { NOT_CONNECTED: "Chưa kết nối", CONNECTED: "Đã kết nối", RECONNECT_REQUIRED: "Cần kết nối lại", PLATFORM_DISABLED: "Nền tảng chưa bật Google" };
  return <div className="space-y-6">
    <TaskBanner eyebrow="Tài khoản tuyển dụng" title="Google Meet doanh nghiệp" illustration="company" compact
      description="Kết nối một tài khoản tuyển dụng để mọi HR trong công ty dùng chung khi đặt lịch phỏng vấn." />
    <Link href="/hr/company" className="text-sm text-primary underline">Về hồ sơ công ty</Link>
    {connection.isPending ? <p role="status">Đang tải kết nối…</p> : connection.error ? <Alert variant="destructive">
      <p>{getErrorMessage(connection.error)}</p><Button variant="outline" onClick={() => void connection.refetch()}>Thử lại</Button>
    </Alert> : data && <section className="mx-auto max-w-3xl space-y-5 rounded-2xl border bg-white p-5 sm:p-8">
      <p className="font-medium">{label[data.status]}</p>
      {data.email && <p className="break-all text-lg font-semibold">{data.email}</p>}
      <p className="text-sm text-muted-foreground">Chọn tài khoản do công ty quản lý. Chỉ một HR cần cấp quyền; các HR khác không cần kết nối riêng.</p>
      {data.status === "PLATFORM_DISABLED" ? <div className="space-y-3"><Alert>Vui lòng liên hệ Admin nền tảng để hoàn tất cấu hình Google OAuth.</Alert>
        {data.canDisconnect && <Button variant="outline" disabled={busy} onClick={() => setAction({ mode: "DISCONNECT", version: data.version, email: data.email })}>Ngắt kết nối</Button>}
      </div> : <div className="flex flex-wrap gap-3">
        {data.status === "NOT_CONNECTED" ? <Button disabled={busy} onClick={() => void act("CONNECT")}>{busy ? "Đang xử lý…" : "Kết nối Google"}</Button> : <>
          <Button disabled={busy} onClick={() => setAction({ mode: data.status === "RECONNECT_REQUIRED" ? "RECONNECT" : "REPLACE", version: data.version, email: data.email })}>
            {data.status === "RECONNECT_REQUIRED" ? "Kết nối lại" : "Thay đổi tài khoản"}</Button>
          <Button variant="outline" disabled={busy} onClick={() => setAction({ mode: "DISCONNECT", version: data.version, email: data.email })}>Ngắt kết nối</Button></>}
      </div>}
      {error && <Alert variant="destructive" role="alert">{error}</Alert>}
      <p className="text-sm text-muted-foreground">Thay hoặc ngắt tài khoản sẽ ảnh hưởng việc tạo phòng mới. Link của các lịch đã xác nhận được giữ nguyên.</p>
    </section>}
    {action && <ConfirmDialog title={action.mode === "DISCONNECT" ? "Ngắt kết nối Google?" : "Thay đổi kết nối Google?"}
      description={`Tài khoản hiện tại: ${action.email ?? "chưa có"}. Thao tác áp dụng cho tất cả HR trong công ty. Các phòng đã tạo không tự bị vô hiệu hóa.`}
      confirmLabel={action.mode === "DISCONNECT" ? "Ngắt kết nối" : "Tiếp tục đến Google"} destructive={action.mode === "DISCONNECT"} pending={busy}
      onCancel={() => setAction(null)} onConfirm={() => void act(action.mode, action.version)} />}
  </div>;
}
