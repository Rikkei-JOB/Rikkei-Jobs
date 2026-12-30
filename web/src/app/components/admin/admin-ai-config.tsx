"use client";

import { useState } from "react";
import Link from "next/link";
import { AlertCircle, CheckCircle2, KeyRound, Send, ShieldCheck } from "lucide-react";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { useAiConfig, useSaveAiConfig, useTestAiPrompt } from "@/hooks/use-ai";
import type { AiConfig, AiConfigInput } from "@/services/ai.service";
import { ApiError, getErrorMessage } from "@/services/api";
import "./admin.css";

/**
 * Dán key thì nhận ra hãng theo phần đầu key rồi tự điền tên, địa chỉ, model; gõ tên hãng thì tự điền địa chỉ.
 * Key chỉ có "sk-" thì nhiều hãng dùng chung (OpenAI cũ, DeepSeek…) nên không đoán, tránh gửi key sang nhầm hãng.
 * shortcut: model gợi ý ghi cứng, hãng ngừng model nào thì lúc lưu báo lỗi; cần luôn mới thì lấy danh sách model từ hãng.
 */
const KNOWN_PROVIDERS = [
  { name: "Gemini", baseUrl: "https://generativelanguage.googleapis.com/v1beta", model: "gemini-3.1-flash-lite", key: /^(AIza|AQ\.)/ },
  { name: "OpenAI", baseUrl: "https://api.openai.com/v1", model: "gpt-6-luna", key: /^sk-(proj|svcacct)-/ },
  { name: "Claude", baseUrl: "https://api.anthropic.com/v1", model: "claude-haiku-5-5", key: /^sk-ant-/ },
  { name: "Groq", baseUrl: "https://api.groq.com/openai/v1", model: "openai/gpt-oss-120b", key: /^gsk_/ },
  { name: "OpenRouter", baseUrl: "https://openrouter.ai/api/v1", model: "openai/gpt-oss-120b:free", key: /^sk-or-/ },
];
const MOCK = "Mock";
const ownerOf = (apiKey: string) => KNOWN_PROVIDERS.find(p => p.key.test(apiKey.trim()));
const sameName = (a: string, b: string) => a.trim().toLowerCase() === b.trim().toLowerCase();
const formatTime = (iso: string) => new Intl.DateTimeFormat("vi-VN", { timeZone: "Asia/Ho_Chi_Minh", dateStyle: "short", timeStyle: "short" }).format(new Date(iso));
const toInput = ({ providerName, baseUrl, model, temperature, maxTokens, dailyLimitPerUser, enabled }: AiConfig): AiConfigInput =>
  ({ providerName, baseUrl: baseUrl ?? "", model, apiKey: "", temperature, maxTokens, dailyLimitPerUser, enabled });

/** AI-05: màn "Cấu hình AI" - nhà cung cấp tự gõ, model, API key, max token, hạn mức, bật/tắt; thử prompt với cấu hình đã lưu. */
export function AdminAiConfig() {
  const config = useAiConfig();
  return <div className="adm">
    <TaskBanner eyebrow="Trợ lý AI" title="Cấu hình AI" illustration="dashboard" compact
      description="Đổi nhà cung cấp, mô hình, API key, hạn mức hoặc tắt AI. Có hiệu lực ngay cho lần gọi tiếp theo, không cần triển khai lại." />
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
  const mock = sameName(form.providerName, MOCK);
  const known = KNOWN_PROVIDERS.find(p => p.baseUrl === form.baseUrl);
  const keepsKey = Boolean(config.keyLast4) && form.baseUrl === (config.baseUrl ?? "");
  const keyOwner = ownerOf(form.apiKey);
  // Đổi sang địa chỉ khác thì tên model cũ không còn đúng; quay lại địa chỉ đang dùng thì trả model đã lưu.
  // Key đã biết của hãng khác thì xoá để không gửi nhầm.
  const withBaseUrl = (f: AiConfigInput, baseUrl: string): AiConfigInput => {
    if (baseUrl === f.baseUrl) return f;
    const owner = ownerOf(f.apiKey);
    return { ...f, baseUrl, apiKey: owner && baseUrl && owner.baseUrl !== baseUrl ? "" : f.apiKey,
      model: baseUrl && baseUrl === config.baseUrl ? config.model : "" };
  };
  const typeKey = (apiKey: string) => {
    setSaved(false);
    setForm(f => {
      const owner = ownerOf(apiKey);
      if (!owner) return { ...f, apiKey };
      const next = withBaseUrl({ ...f, apiKey }, owner.baseUrl);
      return { ...next, providerName: next.baseUrl === f.baseUrl ? f.providerName : owner.name, model: next.model || owner.model };
    });
  };
  const typeProvider = (name: string) => {
    setSaved(false);
    setForm(f => {
      const match = KNOWN_PROVIDERS.find(p => sameName(p.name, name));
      const next = sameName(name, config.providerName) ? config.baseUrl ?? "" : match ? match.baseUrl
        : KNOWN_PROVIDERS.some(p => p.baseUrl === f.baseUrl) ? "" : f.baseUrl;
      return { ...withBaseUrl(f, next), providerName: name };
    });
  };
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

      <div className="grid gap-1.5">
        <label className="adm-label">API key
          <input className="adm-input" type="password" autoComplete="new-password" spellCheck={false} maxLength={500} value={form.apiKey} disabled={!config.keyStorageReady}
            required={!mock && form.enabled && !keepsKey} placeholder={!mock && keepsKey ? "Để trống để giữ key đang dùng" : "Dán API key"} aria-describedby="ai-key-hint" onChange={event => typeKey(event.target.value)} />
        </label>
        <div id="ai-key-hint" aria-live="polite">
          {!config.keyStorageReady ? <small className="adm-warn"><KeyRound aria-hidden="true" />Máy chủ chưa đặt AI_KEY_ENCRYPTION_KEY nên chưa lưu được API key.</small>
            : form.apiKey && keyOwner ? <small className="adm-muted">Đây là key của {keyOwner.name}. Các ô bên dưới đã điền sẵn, chỉ cần bấm Lưu cấu hình.</small>
            : form.apiKey ? <small className="adm-warn"><KeyRound aria-hidden="true" />Không nhận ra hãng từ key này. Kiểm tra nhà cung cấp, mô hình và địa chỉ bên dưới cho đúng hãng.</small>
            : mock ? <small className="adm-muted">Mock không cần API key. Dán key để dùng AI thật.</small>
            : keepsKey ? <small className="adm-muted">Đang dùng key ••••{config.keyLast4}. Dán key mới để đổi, các ô bên dưới tự điền theo hãng.</small>
            : <small className="adm-warn"><KeyRound aria-hidden="true" />Chưa có API key cho nhà cung cấp này.</small>}
        </div>
      </div>

      <div className="adm-form-2">
        <label className="adm-label">Nhà cung cấp AI
          <input className="adm-input" list="ai-providers" value={form.providerName} required pattern=".*\S.*" title="Nhập nhà cung cấp" maxLength={60} autoComplete="off" placeholder="Ví dụ: Gemini, Groq" onChange={event => typeProvider(event.target.value)} />
          <datalist id="ai-providers">{[...KNOWN_PROVIDERS.map(p => p.name), MOCK].map(name => <option key={name} value={name} />)}</datalist>
          {fieldErrors.providerName && <small className="adm-error">{fieldErrors.providerName}</small>}
        </label>
        {!mock && <label className="adm-label">Mô hình AI
          <input className="adm-input" value={form.model} required pattern=".*\S.*" title="Nhập tên mô hình" maxLength={100} autoComplete="off" placeholder={known ? `Ví dụ: ${known.model}` : "Tên mô hình"} onChange={event => set("model", event.target.value)} />
          {fieldErrors.model && <small className="adm-error">{fieldErrors.model}</small>}
        </label>}
      </div>

      {mock ? <small className="adm-muted">Mock trả lời mẫu, không gọi mạng.</small>
        : <label className="adm-label">Địa chỉ API
          <input className="adm-input" type="url" value={form.baseUrl} required maxLength={300} autoComplete="off" spellCheck={false} placeholder="https://…" aria-describedby="ai-url-hint"
            onChange={event => { const value = event.target.value; setSaved(false); setForm(f => withBaseUrl(f, value)); }} />
          <small id="ai-url-hint" className="adm-muted">Hãng quen tự điền. Hãng khác cần có API tương thích OpenAI, chép địa chỉ từ tài liệu của hãng.</small>
          {fieldErrors.baseUrl && <small className="adm-error">{fieldErrors.baseUrl}</small>}
        </label>}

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
        <button type="submit" className="adm-btn" data-tone="primary" disabled={save.isPending || !dirty}>{save.isPending ? "Đang kiểm tra và lưu…" : "Lưu cấu hình"}</button>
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
