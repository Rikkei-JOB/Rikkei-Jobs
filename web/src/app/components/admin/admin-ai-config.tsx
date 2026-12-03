"use client";

import { useState } from "react";
import Link from "next/link";
import { AlertCircle, CheckCircle2, KeyRound, Send, ShieldCheck } from "lucide-react";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { useAiConfig, useSaveAiConfig, useTestAiPrompt } from "@/hooks/use-ai";
import type { AiConfig, AiConfigInput, AiProvider } from "@/services/ai.service";
import { ApiError, getErrorMessage } from "@/services/api";
import "./admin.css";

const PROVIDER_LABEL: Record<AiProvider, string> = { OPENAI: "OpenAI", GEMINI: "Google Gemini", CLAUDE: "Anthropic Claude", MOCK: "Mock (không gọi mạng)" };
const formatTime = (iso: string) => new Intl.DateTimeFormat("vi-VN", { timeZone: "Asia/Ho_Chi_Minh", dateStyle: "short", timeStyle: "short" }).format(new Date(iso));
const toInput = ({ provider, model, temperature, maxTokens, dailyLimitPerUser, enabled }: AiConfig): AiConfigInput =>
  ({ provider, model, temperature, maxTokens, dailyLimitPerUser, enabled });

/** AI-05: màn "Cấu hình AI" - provider/model, nhiệt độ, max token, hạn mức, bật/tắt; thử prompt với cấu hình đã lưu. */
export function AdminAiConfig() {
  const config = useAiConfig();
  return <div className="adm">
    <TaskBanner eyebrow="Trợ lý AI" title="Cấu hình AI" illustration="dashboard" compact
      description="Đổi provider, model, nhiệt độ, hạn mức hoặc tắt AI. Có hiệu lực ngay cho lần gọi tiếp theo, không cần triển khai lại." />
    {config.error ? <div role="alert" className="adm-panel adm-panel-body"><p>{getErrorMessage(config.error)}</p></div>
      : config.isPending ? <div className="h-80 rounded-2xl bg-muted motion-safe:animate-pulse" role="status" aria-label="Đang tải" />
      : <div className="adm-columns">
        <ConfigForm config={config.data} />
        <TestPrompt enabled={config.data.enabled} />
      </div>}
  </div>;
}

function ConfigForm({ config }: { config: AiConfig }) {
  const save = useSaveAiConfig();
  const [form, setForm] = useState<AiConfigInput>(() => toInput(config));
  const [saved, setSaved] = useState(false);

  const set = <K extends keyof AiConfigInput>(key: K, value: AiConfigInput[K]) => { setSaved(false); setForm(f => ({ ...f, [key]: value })); };
  const option = config.providers.find(p => p.provider === form.provider);
  const fieldErrors = save.error instanceof ApiError && save.error.errors && typeof save.error.errors === "object" ? save.error.errors as Record<string, string> : {};
  const dirty = JSON.stringify(form) !== JSON.stringify(toInput(config));

  return <form className="adm-panel" onSubmit={event => { event.preventDefault(); save.mutate(form, { onSuccess: data => { setForm(toInput(data)); setSaved(true); } }); }}>
    <div className="adm-panel-head"><h2><ShieldCheck aria-hidden="true" />Cấu hình đang dùng</h2>
      <span className="adm-muted">Cập nhật {formatTime(config.updatedAt)}{config.updatedBy ? "" : " (tạo từ biến môi trường)"}</span></div>
    <div className="adm-panel-body grid gap-4">
      <label className="adm-switch">
        <input type="checkbox" role="switch" checked={form.enabled} onChange={event => set("enabled", event.target.checked)} />
        <span><strong>{form.enabled ? "AI đang bật" : "AI đang tắt"}</strong>
          <small>{form.enabled ? "Mọi tính năng AI gọi mô hình theo cấu hình dưới đây." : "Mọi tính năng AI báo \"AI đang tạm tắt\", không gọi mô hình."}</small></span>
      </label>

      <div className="adm-form-2">
        <div className="adm-label"><span>Provider</span>
          <SelectMenu aria-label="Provider" value={form.provider} onValueChange={value => set("provider", value as AiProvider)}
            options={config.providers.map(p => ({ value: p.provider, label: PROVIDER_LABEL[p.provider] }))} />
          {option && !option.keyConfigured && <small className="adm-warn"><KeyRound aria-hidden="true" />Chưa có API key cho {PROVIDER_LABEL[form.provider]} trong biến môi trường: mọi lần gọi sẽ lỗi và dùng câu mặc định.</small>}
        </div>
        <label className="adm-label">Model
          <input className="adm-input" value={form.model} maxLength={100} onChange={event => set("model", event.target.value)} placeholder={option?.defaultModel} aria-describedby="ai-model-hint" />
          <small id="ai-model-hint" className="adm-muted">Để trống thì dùng {option?.defaultModel}.</small>
          {fieldErrors.model && <small className="adm-error">{fieldErrors.model}</small>}
        </label>
      </div>

      <label className="adm-label">Nhiệt độ: {form.temperature.toFixed(2)}
        <input type="range" min={0} max={2} step={0.05} value={form.temperature} onChange={event => set("temperature", Number(event.target.value))} aria-describedby="ai-temp-hint" />
        <small id="ai-temp-hint" className="adm-muted">Thấp: trả lời ổn định, sát dữ liệu. Cao: đa dạng hơn. Claude chỉ nhận tối đa 1.</small>
        {fieldErrors.temperature && <small className="adm-error">{fieldErrors.temperature}</small>}
      </label>

      <div className="adm-form-2">
        <label className="adm-label">Số token tối đa mỗi câu trả lời
          <input className="adm-input" type="number" min={1} max={8192} required value={form.maxTokens} onChange={event => set("maxTokens", Number(event.target.value))} />
          {fieldErrors.maxTokens && <small className="adm-error">{fieldErrors.maxTokens}</small>}
        </label>
        <label className="adm-label">Hạn mức mỗi tài khoản (lượt/ngày)
          <input className="adm-input" type="number" min={1} max={10000} required value={form.dailyLimitPerUser} onChange={event => set("dailyLimitPerUser", Number(event.target.value))} aria-describedby="ai-limit-hint" />
          <small id="ai-limit-hint" className="adm-muted">1 lượt = 1 lần gọi mô hình. Gợi ý việc làm dùng tối đa 5 lượt mỗi lần làm mới.</small>
          {fieldErrors.dailyLimitPerUser && <small className="adm-error">{fieldErrors.dailyLimitPerUser}</small>}
        </label>
      </div>

      {save.isError && <p role="alert" className="adm-error flex items-center gap-1.5"><AlertCircle className="size-4" aria-hidden="true" />{getErrorMessage(save.error)}</p>}
      {saved && !dirty && <p role="status" className="adm-ok"><CheckCircle2 aria-hidden="true" />Đã lưu. Lần gọi AI tiếp theo dùng cấu hình mới.</p>}
      <div className="flex flex-wrap gap-2">
        <button type="submit" className="adm-btn" data-tone="primary" disabled={save.isPending || !dirty}>{save.isPending ? "Đang lưu…" : "Lưu cấu hình"}</button>
        <button type="button" className="adm-btn" disabled={save.isPending || !dirty} onClick={() => { setSaved(false); setForm(toInput(config)); }}>Hoàn tác</button>
      </div>
    </div>
  </form>;
}

const SAMPLE = "Tôi là An, email a@b.com, số 0912345678. Gợi ý giúp tôi kỹ năng cần học để làm Java Backend.";

function TestPrompt({ enabled }: { enabled: boolean }) {
  const test = useTestAiPrompt();
  const [prompt, setPrompt] = useState(SAMPLE);
  return <section className="adm-panel" aria-labelledby="ai-test-title">
    <div className="adm-panel-head"><h2 id="ai-test-title"><Send aria-hidden="true" />Thử prompt</h2><Link href="/admin/ai-logs" className="adm-link">Xem nhật ký</Link></div>
    <div className="adm-panel-body grid gap-3">
      <p className="adm-muted">Gọi AI với cấu hình <strong>đã lưu</strong>, như mọi tính năng: che dữ liệu cá nhân, tính lượt của bạn và ghi nhật ký (tính năng TEST).{!enabled && " AI đang tắt nên sẽ nhận câu báo tạm tắt."}</p>
      <textarea className="adm-input" aria-label="Prompt thử" rows={5} maxLength={4000} value={prompt} onChange={event => setPrompt(event.target.value)} />
      <div><button type="button" className="adm-btn" data-tone="primary" disabled={test.isPending || !prompt.trim()} onClick={() => test.mutate(prompt.trim())}>
        <Send aria-hidden="true" />{test.isPending ? "Đang gọi…" : "Gửi thử"}</button></div>
      {test.isError && <p role="alert" className="adm-error flex items-center gap-1.5"><AlertCircle className="size-4" aria-hidden="true" />{getErrorMessage(test.error)}</p>}
      {test.data && <dl className="adm-io">
        <dt>Prompt đã gửi mô hình (đã che)</dt><dd>{test.data.maskedPrompt}</dd>
        <dt>Phản hồi</dt><dd>{test.data.response}</dd>
      </dl>}
    </div>
  </section>;
}
