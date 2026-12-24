"use client";

import { Fragment, Suspense, useState } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Ban, BarChart3, CheckCircle2, ChevronDown, ScrollText, XCircle } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { useAiLogs, useAiUsageSummary } from "@/hooks/use-ai";
import type { AiCallStatus, AiFeature, AiLog, AiUsageSummary } from "@/services/ai.service";
import { getErrorMessage } from "@/services/api";
import "./admin.css";

const PAGE_SIZE = 20;
const FEATURES: AiFeature[] = ["RECOMMEND", "CV", "PRACTICE", "CHAT", "TEST"];
const STATUSES: AiCallStatus[] = ["OK", "ERROR", "BLOCKED"];
export const FEATURE_LABEL: Record<AiFeature, string> = { RECOMMEND: "Gợi ý việc làm", CV: "Hỗ trợ CV", PRACTICE: "Luyện phỏng vấn", CHAT: "Trò chuyện", TEST: "Thử prompt" };
/** Màu trạng thái dành riêng (good / critical / warning), luôn đi kèm biểu tượng và chữ. */
const STATUS_META: Record<AiCallStatus, { label: string; color: string; icon: typeof CheckCircle2 }> = {
  OK: { label: "Thành công", color: "#0aac23", icon: CheckCircle2 },
  ERROR: { label: "Lỗi", color: "#dc3c3d", icon: XCircle },
  BLOCKED: { label: "Bị chặn", color: "#fbb315", icon: Ban },
};
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const DATE = /^\d{4}-\d{2}-\d{2}$/;
const formatTime = (iso: string) => new Intl.DateTimeFormat("vi-VN", { timeZone: "Asia/Ho_Chi_Minh", dateStyle: "short", timeStyle: "medium" }).format(new Date(iso));
const formatDay = (date: string) => { const [, m, d] = date.split("-"); return `${d}/${m}`; };
const num = (n: number) => n.toLocaleString("vi-VN");

export function AdminAiLogs() {
  return <Suspense fallback={null}><AdminAiLogsContent /></Suspense>;
}

function AdminAiLogsContent() {
  const params = useSearchParams();
  const router = useRouter();
  const pathname = usePathname();
  const pick = <T extends string>(key: string, allowed: readonly T[]) => (allowed.includes(params.get(key) as T) ? params.get(key) as T : undefined);
  const feature = pick("feature", FEATURES);
  const status = pick("status", STATUSES);
  const userId = UUID.test(params.get("userId") ?? "") ? params.get("userId")! : undefined;
  const from = DATE.test(params.get("from") ?? "") ? params.get("from")! : undefined;
  const to = DATE.test(params.get("to") ?? "") ? params.get("to")! : undefined;
  const rawPage = Number(params.get("page") ?? "1");
  const page = Number.isInteger(rawPage) && rawPage > 0 ? rawPage : 1;
  const [userInput, setUserInput] = useState(userId ?? "");
  const [openId, setOpenId] = useState<number | null>(null);

  function navigate(next: Record<string, string | undefined>) {
    const merged: Record<string, string | undefined> = { feature, status, userId, from, to, page: undefined, ...next };
    const query = new URLSearchParams();
    for (const [key, value] of Object.entries(merged)) if (value) query.set(key, value);
    setOpenId(null);
    router.replace(`${pathname}${query.size ? `?${query}` : ""}`, { scroll: false });
  }

  const summary = useAiUsageSummary({ from, to });
  const list = useAiLogs({ feature, status, userId, from, to, page, size: PAGE_SIZE });
  const lastPage = list.data ? Math.max(1, Math.ceil(list.data.total / list.data.size)) : 1;
  const userInvalid = userInput.trim() !== "" && !UUID.test(userInput.trim());

  return <div className="adm">
    <TaskBanner eyebrow="Trợ lý AI" title="Nhật ký AI" illustration="dashboard" compact
      description="Mọi lần gọi AI, kể cả bị chặn. Prompt và phản hồi đã che email, số điện thoại, CCCD trước khi lưu." />

    <div className="adm-toolbar" role="search" aria-label="Lọc nhật ký">
      <SelectMenu aria-label="Lọc theo tính năng" value={feature ?? ""} className="ui-select-trigger w-auto min-w-44"
        onValueChange={value => navigate({ feature: value || undefined })}
        options={[{ value: "", label: "Mọi tính năng" }, ...FEATURES.map(f => ({ value: f, label: FEATURE_LABEL[f] }))]} />
      <SelectMenu aria-label="Lọc theo trạng thái" value={status ?? ""} className="ui-select-trigger w-auto min-w-40"
        onValueChange={value => navigate({ status: value || undefined })}
        options={[{ value: "", label: "Mọi trạng thái" }, ...STATUSES.map(s => ({ value: s, label: STATUS_META[s].label }))]} />
      <label className="adm-date">Từ<input type="date" className="adm-input" value={from ?? ""} max={to} onChange={event => navigate({ from: event.target.value || undefined })} /></label>
      <label className="adm-date">Đến<input type="date" className="adm-input" value={to ?? ""} min={from} onChange={event => navigate({ to: event.target.value || undefined })} /></label>
      <form className="adm-date" onSubmit={event => { event.preventDefault(); if (!userInvalid) navigate({ userId: userInput.trim() || undefined }); }}>
        <label className="sr-only" htmlFor="ai-log-user">Mã tài khoản</label>
        <input id="ai-log-user" className="adm-input w-80 max-w-full" value={userInput} onChange={event => setUserInput(event.target.value)}
          placeholder="Mã tài khoản (UUID), Enter để lọc" aria-invalid={userInvalid} />
      </form>
      {(feature || status || userId || from || to) && <button type="button" className="adm-link" onClick={() => { setUserInput(""); navigate({ feature: undefined, status: undefined, userId: undefined, from: undefined, to: undefined }); }}>Xoá bộ lọc</button>}
    </div>
    {userInvalid && <p className="adm-error -mt-4">Mã tài khoản phải là UUID.</p>}

    <section className="adm-panel" aria-labelledby="ai-usage-title">
      <div className="adm-panel-head"><h2 id="ai-usage-title"><BarChart3 aria-hidden="true" />Lượt dùng theo ngày</h2>
        {summary.data && <span className="adm-muted">{formatDay(summary.data.from)} – {formatDay(summary.data.to)}{from || to ? "" : " (14 ngày gần nhất)"}</span>}</div>
      <div className="adm-panel-body">
        {summary.error ? <p role="alert">{getErrorMessage(summary.error)}</p>
          : !summary.data ? <div className="h-56 rounded-xl bg-[var(--surface-border)] motion-safe:animate-pulse" role="status" aria-label="Đang tải" />
          : <UsageOverview data={summary.data} />}
      </div>
    </section>

    {list.error ? <div role="alert" className="adm-panel adm-panel-body"><p>{getErrorMessage(list.error)}</p><Button variant="outline" className="mt-3" onClick={() => list.refetch()}>Thử lại</Button></div>
      : list.isPending ? <div className="space-y-3" role="status" aria-label="Đang tải">{[0, 1, 2, 3].map(i => <div key={i} className="h-12 rounded-xl bg-[var(--surface-border)] motion-safe:animate-pulse" />)}</div>
      : list.data.items.length === 0 ? <p className="adm-panel adm-empty flex-wrap justify-center py-10"><ScrollText aria-hidden="true" />Không có lần gọi nào khớp bộ lọc.{" "}
          <Button variant="link" onClick={() => void list.refetch()}>Làm mới</Button>
        </p>
      : <>
        <div className="adm-table-wrap" aria-busy={list.isPlaceholderData}>
          <table className="adm-table">
            <caption className="sr-only">Nhật ký gọi AI, bấm một dòng để xem prompt và phản hồi</caption>
            <thead><tr><th>Thời gian</th><th>Tính năng</th><th>Tài khoản</th><th>Nhà cung cấp / mô hình</th><th>Token vào / ra</th><th>Thời gian xử lý</th><th>Trạng thái</th><th><span className="sr-only">Chi tiết</span></th></tr></thead>
            <tbody>{list.data.items.map(log => <Fragment key={log.id}>
              <tr data-open={openId === log.id || undefined} className="adm-row-click" onClick={() => setOpenId(id => (id === log.id ? null : log.id))}>
                <td className="whitespace-nowrap">{formatTime(log.createdAt)}</td>
                <td>{FEATURE_LABEL[log.feature]}</td>
                <td><button type="button" className="adm-code" title="Lọc theo tài khoản này" onClick={event => { event.stopPropagation(); setUserInput(log.userId); navigate({ userId: log.userId }); }}>{log.userId.slice(0, 8)}…</button></td>
                <td><span className="adm-muted">{log.provider}</span> {log.model}</td>
                <td className="whitespace-nowrap">{log.tokensIn ?? "–"} / {log.tokensOut ?? "–"}</td>
                <td className="whitespace-nowrap">{log.latencyMs == null ? "–" : `${num(log.latencyMs)} ms`}</td>
                <td><StatusBadge status={log.status} /></td>
                <td><button type="button" className="adm-btn" aria-expanded={openId === log.id} aria-label="Xem prompt và phản hồi" onClick={event => { event.stopPropagation(); setOpenId(id => (id === log.id ? null : log.id)); }}>
                  <ChevronDown aria-hidden="true" className={openId === log.id ? "rotate-180" : undefined} /></button></td>
              </tr>
              {openId === log.id && <tr data-open><td colSpan={8}><LogDetail log={log} /></td></tr>}
            </Fragment>)}</tbody>
          </table>
        </div>
        <nav className="adm-pager" aria-label="Phân trang">
          <span>{num(list.data.total)} lần gọi · Trang {page} / {lastPage}</span>
          {list.data.total > list.data.size && <div className="flex gap-2">
            <Button variant="outline" size="sm" disabled={page <= 1} onClick={() => navigate({ page: String(page - 1) })}>Trước</Button>
            <Button variant="outline" size="sm" disabled={page >= lastPage} onClick={() => navigate({ page: String(page + 1) })}>Sau</Button>
          </div>}
        </nav>
      </>}
  </div>;
}

function StatusBadge({ status }: { status: AiCallStatus }) {
  const meta = STATUS_META[status];
  const Icon = meta.icon;
  return <span className="adm-status"><Icon aria-hidden="true" style={{ color: meta.color }} />{meta.label}</span>;
}

function LogDetail({ log }: { log: AiLog }) {
  return <dl className="adm-io">
    <dt>Prompt (đã che dữ liệu cá nhân)</dt><dd>{log.promptMasked}</dd>
    <dt>Phản hồi</dt><dd>{log.response ?? <span className="adm-muted">Không có phản hồi</span>}</dd>
    {log.errorMessage && <><dt>Lý do</dt><dd>{log.errorMessage}</dd></>}
    <dt>Mã tài khoản</dt><dd className="adm-code w-fit">{log.userId}</dd>
  </dl>;
}

/** Ô số tổng, biểu đồ cột chồng theo trạng thái mỗi ngày, bảng theo tính năng (cũng là dạng bảng của số liệu). */
function UsageOverview({ data }: { data: AiUsageSummary }) {
  const max = Math.max(1, ...data.byDay.map(d => d.total));
  const [hover, setHover] = useState<number | null>(null);
  const tiles = [
    { label: "Tổng lượt gọi", value: data.total.total, sub: `${num(data.total.ok)} thành công` },
    { label: "Lỗi", value: data.total.error, sub: "Mô hình lỗi hoặc quá hạn" },
    { label: "Bị chặn", value: data.total.blocked, sub: "AI tắt hoặc vượt hạn mức" },
    { label: "Token vào / ra", value: data.total.tokensIn + data.total.tokensOut, sub: `${num(data.total.tokensIn)} / ${num(data.total.tokensOut)}` },
  ];
  const day = hover == null ? null : data.byDay[hover];
  return <div className="grid gap-5">
    <div className="adm-stats">{tiles.map(t => <div key={t.label} className="adm-stat"><span>{t.label}</span><strong>{num(t.value)}</strong><small>{t.sub}</small></div>)}</div>

    <div>
      <div className="adm-legend" aria-hidden="true">{STATUSES.map(s => <span key={s}><i style={{ background: STATUS_META[s].color }} />{STATUS_META[s].label}</span>)}</div>
      <div className="adm-chart" role="img" aria-label={`Biểu đồ lượt gọi AI theo ngày, cao nhất ${max} lượt/ngày. Số liệu chi tiết ở bảng theo tính năng và nhật ký bên dưới.`}
        onMouseLeave={() => setHover(null)}>
        <div className="adm-chart-axis"><span>{max}</span><span>0</span></div>
        <div className="adm-chart-plot">
          {data.byDay.map((d, i) => <div key={d.date} className="adm-chart-col" data-active={hover === i || undefined} onMouseEnter={() => setHover(i)}>
            <div className="adm-chart-stack" style={{ height: `${(d.total / max) * 100}%` }}>
              {STATUSES.map(s => { const v = s === "OK" ? d.ok : s === "ERROR" ? d.error : d.blocked; return v > 0 && <span key={s} style={{ flexGrow: v, background: STATUS_META[s].color }} />; })}
            </div>
            <small>{formatDay(d.date)}</small>
          </div>)}
          {day && <div className="adm-tip" style={{ left: `${((hover! + 0.5) / data.byDay.length) * 100}%` }} role="status">
            <strong>{formatDay(day.date)}: {num(day.total)} lượt</strong>
            {STATUSES.map(s => <span key={s}><i style={{ background: STATUS_META[s].color }} />{STATUS_META[s].label}: {num(s === "OK" ? day.ok : s === "ERROR" ? day.error : day.blocked)}</span>)}
            <span>Token: {num(day.tokensIn)} / {num(day.tokensOut)}</span>
          </div>}
        </div>
      </div>
    </div>

    {data.byFeature.length > 0 && <div className="adm-table-wrap">
      <table className="adm-table adm-table-compact">
        <caption className="sr-only">Lượt dùng theo tính năng</caption>
        <thead><tr><th>Tính năng</th><th>Tổng lượt</th><th>Thành công</th><th>Lỗi</th><th>Bị chặn</th><th>Token vào</th><th>Token ra</th></tr></thead>
        <tbody>{data.byFeature.map(f => <tr key={f.feature}><td>{FEATURE_LABEL[f.feature]}</td><td>{num(f.total)}</td><td>{num(f.ok)}</td><td>{num(f.error)}</td><td>{num(f.blocked)}</td><td>{num(f.tokensIn)}</td><td>{num(f.tokensOut)}</td></tr>)}</tbody>
      </table>
    </div>}
  </div>;
}
