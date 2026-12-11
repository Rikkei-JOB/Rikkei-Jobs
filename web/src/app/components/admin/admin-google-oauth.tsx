"use client";
import { useState, type FormEvent } from "react";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { Input } from "@/app/components/ui/input";
import { Button } from "@/app/components/ui/button";
import { Alert } from "@/app/components/ui/alert";
import { useGoogleSettings } from "@/hooks/use-google-meet";
import { useAuthStore } from "@/hooks/use-auth-store";
import { googleMeetService } from "@/services/google-meet.service";
import { ApiError, getErrorMessage } from "@/services/api";
import type { GoogleOAuthSettings } from "@/interface/google-meet";
export function AdminGoogleOAuth() {
  const settings = useGoogleSettings();
  return <div className="space-y-6">
    <TaskBanner eyebrow="Tích hợp nền tảng" title="Google OAuth" illustration="dashboard" compact
      description="Cấu hình ứng dụng Google chung. HR của mỗi doanh nghiệp sẽ kết nối tài khoản tuyển dụng riêng." />
    {settings.isPending ? <p role="status">Đang tải cấu hình…</p> : settings.error ? <Alert variant="destructive">
      <p>{getErrorMessage(settings.error)}</p><Button variant="outline" onClick={() => void settings.refetch()}>Thử lại</Button>
    </Alert> : <SettingsForm key={settings.data.revision} settings={settings.data} refresh={() => settings.refetch()} />}
  </div>;
}
function SettingsForm({ settings: initialSettings, refresh }: { settings: GoogleOAuthSettings; refresh: () => Promise<unknown> }) {
  const [settings, setSettings] = useState(initialSettings);
  const [clientId, setClientId] = useState(settings.clientId ?? "");
  const [secret, setSecret] = useState("");
  const [enabled, setEnabled] = useState(settings.enabled);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  async function save(event: FormEvent) {
    event.preventDefault(); if (busy) return;
    const session = useAuthStore.getState();
    setBusy(true); setError(""); setMessage("");
    try {
      const saved = await googleMeetService.saveSettings({ expectedRevision: settings.revision, enabled, clientId,
        ...(secret.trim() ? { clientSecret: secret } : {}) });
      if (useAuthStore.getState().token !== session.token) return;
      setSettings(saved); setSecret(""); setMessage("Đã lưu cấu hình Google OAuth.");
      // A refetch is explicit on conflict; keeping the saved confirmation visible avoids a remount here.
    } catch (cause) {
      setError(getErrorMessage(cause));
      if (cause instanceof ApiError && cause.status === 409) await refresh();
    } finally { setBusy(false); }
  }
  return <form onSubmit={save} className="mx-auto max-w-3xl space-y-5 rounded-2xl border bg-white p-5 sm:p-8">
    <div className="flex items-center gap-3"><input id="google-enabled" type="checkbox" checked={enabled} onChange={e => setEnabled(e.target.checked)} disabled={busy} />
      <label htmlFor="google-enabled" className="font-medium">Bật kết nối Google cho nền tảng</label></div>
    <p className="text-sm text-muted-foreground">{settings.ready ? "Đã có thông tin cấu hình. Quyền Google được xác nhận khi doanh nghiệp kết nối." : "Cần Client ID, Client Secret và khóa mã hóa phía máy chủ để sử dụng."}</p>
    <div className="space-y-2"><label htmlFor="google-client-id">Client ID</label><Input id="google-client-id" value={clientId} onChange={e => setClientId(e.target.value)} disabled={busy} autoComplete="off" maxLength={255} /></div>
    <div className="space-y-2"><label htmlFor="google-client-secret">Client Secret</label><Input id="google-client-secret" type="password" value={secret} onChange={e => setSecret(e.target.value)} disabled={busy} autoComplete="new-password" maxLength={8192} />
      <p className="text-sm text-muted-foreground">{settings.secretConfigured ? "Đã lưu secret. Để trống để giữ nguyên; đổi Client ID phải nhập secret mới." : "Chỉ nhập secret từ ứng dụng Google do nền tảng quản lý."}</p></div>
    <div className="space-y-2"><label htmlFor="google-redirect">Redirect URI</label><Input id="google-redirect" readOnly value={settings.redirectUri} />
      <p className="text-sm text-muted-foreground">Đăng ký chính xác địa chỉ này trong Google Cloud Console. Thay Client ID sẽ yêu cầu các công ty kết nối lại.</p></div>
    {error && <Alert variant="destructive" role="alert">{error}</Alert>}
    {message && <p role="status" className="text-sm text-green-800">{message}</p>}
    <div className="flex flex-wrap gap-3"><Button disabled={busy} type="submit">{busy ? "Đang lưu…" : "Lưu cấu hình"}</Button>
      <Button type="button" variant="outline" disabled={busy} onClick={() => void refresh()}>Tải lại cấu hình</Button></div>
  </form>;
}
