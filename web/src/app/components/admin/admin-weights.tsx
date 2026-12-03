"use client";

import { useState, type FormEvent } from "react";
import { AlertCircle, BookOpen, CheckCircle2, ClipboardCheck, GraduationCap, Scale, UserCheck, type LucideIcon } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { useSaveWeights, useScoreWeights } from "@/hooks/use-admin";
import type { ScoreWeights, WeightSource } from "@/interface/admin";
import { WEIGHT_SOURCE_LABEL, errorText, fieldError, formatDateTime, formatNumber } from "./admin-format";
import "./admin.css";

const SOURCE_META: Record<WeightSource, { icon: LucideIcon; color: string; hint: string }> = {
  LMS: { icon: BookOpen, color: "var(--brand)", hint: "Điểm môn học đồng bộ từ LMS" },
  EXAM: { icon: ClipboardCheck, color: "#e35d65", hint: "Kết quả thi của Khảo thí" },
  INTERNSHIP: { icon: GraduationCap, color: "#f4a3a8", hint: "Đánh giá cuối đợt thực tập" },
  MENTOR: { icon: UserCheck, color: "#94a3b8", hint: "Phiếu đánh giá của mentor" },
};

/** Trọng số nguồn điểm (NT-12): đủ 4 nguồn, tổng phải bằng 100 (máy chủ kiểm lại). DG-03 đọc để gộp điểm. */
export function AdminWeights() {
  const weights = useScoreWeights();
  // Thông báo nằm ngoài form: lưu xong dữ liệu tải lại làm form dựng lại (key theo updatedAt).
  const [saved, setSaved] = useState(false);

  return <div className="adm">
    <TaskBanner eyebrow="Danh mục" title="Trọng số nguồn điểm" illustration="dashboard" compact
      description="Tỉ lệ đóng góp của từng nguồn khi gộp điểm năng lực ứng viên. Tổng bốn nguồn phải bằng 100%." />
    {saved && <p role="status" className="adm-note" data-tone="success"><CheckCircle2 aria-hidden="true" />Đã lưu trọng số. Thay đổi được ghi vào Lịch sử thay đổi.</p>}
    {weights.error ? <div role="alert" className="adm-panel adm-panel-body"><p>{errorText(weights.error)}</p><Button variant="outline" className="mt-3" onClick={() => weights.refetch()}>Thử lại</Button></div>
      : weights.isPending || !weights.data ? <div className="h-64 rounded-xl bg-muted motion-safe:animate-pulse" role="status" aria-label="Đang tải" />
      : <WeightsForm key={weights.data.updatedAt ?? "initial"} current={weights.data} onSaved={setSaved} />}
  </div>;
}

function WeightsForm({ current, onSaved }: { current: ScoreWeights; onSaved(saved: boolean): void }) {
  const save = useSaveWeights();
  const [values, setValues] = useState<Record<string, string>>(Object.fromEntries(current.weights.map(w => [w.source, String(w.weight)])));
  const [reason, setReason] = useState("");
  const numbers = current.weights.map(w => ({ source: w.source, value: Number(values[w.source]) || 0 }));
  const total = numbers.reduce((sum, item) => sum + item.value, 0);
  const totalOk = Math.abs(total - 100) < 1e-9;
  const changed = current.weights.some(w => Number(values[w.source]) !== Number(w.weight));

  function submit(event: FormEvent) {
    event.preventDefault();
    onSaved(false);
    save.mutate({ weights: current.weights.map(w => ({ source: w.source, weight: Number(values[w.source]) })), reason: reason.trim() || undefined },
      { onSuccess: () => onSaved(true) });
  }

  return <form className="adm-panel" onSubmit={submit} aria-label="Trọng số nguồn điểm">
    <div className="adm-panel-head"><h2><Scale aria-hidden="true" />Tỉ lệ theo nguồn</h2>
      {current.updatedAt && <span className="adm-muted">Cập nhật lần cuối {formatDateTime(current.updatedAt)}</span>}</div>
    <div className="adm-panel-body grid gap-5">
      <div className="adm-weights">
        {current.weights.map(w => {
          const meta = SOURCE_META[w.source];
          const value = Number(values[w.source]) || 0;
          const id = `weight-${w.source}`;
          return <div key={w.source} className="adm-weight">
            <header><span className="adm-icon"><meta.icon aria-hidden="true" /></span>
              <label htmlFor={id}>{WEIGHT_SOURCE_LABEL[w.source]}</label></header>
            <div className="adm-weight-input">
              <input id={id} className="adm-input" type="number" inputMode="decimal" min={0} max={100} step="0.01" required
                value={values[w.source] ?? ""} onChange={event => setValues(prev => ({ ...prev, [w.source]: event.target.value }))}
                aria-describedby={`${id}-hint`} />
              <span className="adm-muted">%</span>
            </div>
            <div className="adm-bar" aria-hidden="true"><span style={{ width: `${Math.min(100, Math.max(0, value))}%`, background: meta.color }} /></div>
            <p id={`${id}-hint`} className="adm-hint">{meta.hint}</p>
          </div>;
        })}
      </div>

      <div className="grid gap-2">
        <div className="adm-stack" role="img" aria-label={numbers.map(item => `${WEIGHT_SOURCE_LABEL[item.source]} ${formatNumber(item.value)}%`).join(", ")}>
          {numbers.map(item => <span key={item.source} style={{ width: `${total > 0 ? (item.value / Math.max(total, 100)) * 100 : 0}%`, background: SOURCE_META[item.source].color }} />)}
        </div>
        <p className="adm-total" data-ok={totalOk} aria-live="polite">
          <span>Tổng: {formatNumber(total)} / 100%</span>
          {!totalOk && <span className="text-sm font-medium">{total > 100 ? `Thừa ${formatNumber(total - 100)}%` : `Thiếu ${formatNumber(100 - total)}%`}</span>}
        </p>
      </div>

      <div className="adm-fields" data-cols="2">
        <label className="adm-label" htmlFor="weight-reason">Lý do <span className="adm-hint">(không bắt buộc, ghi vào lịch sử)</span>
          <input id="weight-reason" className="adm-input" value={reason} maxLength={500} onChange={event => setReason(event.target.value)} /></label>
      </div>
      {save.error && <p role="alert" className="adm-note" data-tone="error"><AlertCircle aria-hidden="true" />{fieldError(save.error, "weights") ?? errorText(save.error)}</p>}
      <div className="adm-form-actions">
        <button type="submit" className="adm-btn" data-tone="primary" disabled={save.isPending || !changed}>{save.isPending ? "Đang lưu…" : "Lưu trọng số"}</button>
        <button type="button" className="adm-btn" disabled={save.isPending || !changed}
          onClick={() => setValues(Object.fromEntries(current.weights.map(w => [w.source, String(w.weight)])))}>Hoàn tác</button>
      </div>
    </div>
  </form>;
}
