"use client";

import * as React from "react";
import { Check, RefreshCw, Sparkles, TriangleAlert, X } from "lucide-react";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { Label } from "@/app/components/ui/label";
import { SelectMenu, type SelectOption } from "@/app/components/ui/select-menu";
import { FormDialog } from "@/app/components/profile/form-dialog";
import { BADGE, META, PRIMARY_CTA, SECONDARY_CTA, TONE } from "@/app/components/profile/display";
import { cvService } from "@/services/cv.service";
import { EMPTY_FILTERS, jobBoardService } from "@/services/job-board.service";
import { getErrorMessage } from "@/services/api";
import type { CvAiDraft, CvDetail } from "@/interface/cv";

/** Chỗ trong CV mà AI viết; projectId = null là phần Giới thiệu. */
export interface AiTarget { projectId: string | null; title: string; current: string | null }

const STATUS = {
  DRAFT: { label: "Nháp", tone: TONE.warning },
  ACCEPTED: { label: "Đã dùng", tone: TONE.success },
  DISCARDED: { label: "Đã bỏ", tone: TONE.neutral },
} as const;

export function aiTarget(cv: CvDetail, projectId: string | null): AiTarget {
  if (projectId === null) return { projectId, title: "Giới thiệu", current: cv.sections.find(s => s.section === "SUMMARY")?.text ?? null };
  const item = cv.sections.flatMap(s => s.items).find(i => i.id === projectId);
  // Dòng công nghệ lấy từ hồ sơ, AI không viết lại nên bỏ khỏi phần so sánh.
  return { projectId, title: item?.title ?? "Dự án đã xoá", current: item?.detail?.replace(/^Công nghệ: .*\n?/, "") || null };
}

const NO_JOB: SelectOption = { value: "", label: "Không nhắm tin cụ thể" };
const jobKey = (cvId: string) => `rikkei-jobs-cv-target-job:${cvId}`;

/** Tin tuyển dụng mà mọi lần "AI viết giúp" của CV này nhắm tới. shortcut: chỉ nhớ trên trình duyệt này, cần đồng bộ nhiều máy thì lưu vào bảng cvs. */
export function useTargetJob(cvId: string) {
  const [job, setJob] = React.useState<SelectOption>(() => {
    try {
      const saved = JSON.parse(window.localStorage.getItem(jobKey(cvId)) ?? "null") as SelectOption | null;
      return saved?.value && saved.label ? { value: saved.value, label: saved.label } : NO_JOB;
    } catch { return NO_JOB; }
  });
  function save(next: SelectOption) {
    setJob(next);
    try {
      if (next.value) window.localStorage.setItem(jobKey(cvId), JSON.stringify({ value: next.value, label: next.label }));
      else window.localStorage.removeItem(jobKey(cvId));
    } catch { /* chế độ riêng tư: chỉ nhớ trong phiên */ }
  }
  return [job, save] as const;
}

/** Ô chọn tin ở đầu CV, chọn một lần cho phần Giới thiệu và mọi dự án. */
export function TargetJobSelect({ job, onChange }: { job: SelectOption; onChange: (job: SelectOption) => void }) {
  const [jobs, setJobs] = React.useState<SelectOption[]>([]);
  React.useEffect(() => {
    let ignore = false;
    // Không tải được tin thì vẫn viết được, chỉ thiếu phần nhắm JD.
    jobBoardService.search({ ...EMPTY_FILTERS, sort: "match" }, 1, 50, []).then(page => {
      if (!ignore) setJobs(page.items.map(j => ({ value: j.id, label: `${j.title} · ${j.company.name}` })));
    }).catch(() => {});
    return () => { ignore = true; };
  }, []);
  const options = [NO_JOB, ...jobs];
  if (!options.some(o => o.value === job.value)) options.push(job);
  return <div className="space-y-1.5">
    <Label htmlFor="cv-target-job">Nhắm tới tin tuyển dụng (không bắt buộc)</Label>
    <SelectMenu id="cv-target-job" value={job.value} onValueChange={value => onChange(options.find(o => o.value === value) ?? NO_JOB)} options={options} />
    <p className={META}>Chọn một lần, mọi nút AI viết giúp của CV này sẽ nhấn vào kỹ năng tin đó cần mà bạn đã có.</p>
  </div>;
}

/** Hộp so sánh 2 cột: nội dung CV hiện tại và bản AI đề xuất. */
export function AiWriteDialog({ cv, target, job, initialDraft, unsaved, onClose, onDraftChange, onAccepted }: {
  cv: CvDetail; target: AiTarget; job: SelectOption; initialDraft: CvAiDraft | null; unsaved: boolean;
  onClose: () => void; onDraftChange: () => void; onAccepted: (cv: CvDetail) => void;
}) {
  const [draft, setDraft] = React.useState(initialDraft);
  const [busy, setBusy] = React.useState<"write" | "accept" | "discard" | null>(null);
  const [error, setError] = React.useState<string | null>(null);

  async function run(kind: "write" | "accept" | "discard", action: () => Promise<void>) {
    setBusy(kind); setError(null);
    try { await action(); }
    catch (err) { setError(getErrorMessage(err, "Không thực hiện được. Vui lòng thử lại.")); setBusy(null); }
  }
  const write = () => run("write", async () => {
    setDraft(await cvService.aiWrite(cv.id, { section: target.projectId ? "PROJECT" : "SUMMARY", projectId: target.projectId, jobId: job.value || null }));
    onDraftChange(); setBusy(null);
  });
  const accept = (id: string) => run("accept", async () => {
    await cvService.acceptDraft(id);
    onDraftChange(); onAccepted(await cvService.get(cv.id)); onClose();
  });
  const discard = (id: string) => run("discard", async () => { await cvService.discardDraft(id); onDraftChange(); onClose(); });

  const open = draft?.status === "DRAFT";
  return <FormDialog wide title={`AI viết giúp: ${target.title}`} onClose={() => { if (!busy) onClose(); }}>
    <div className="space-y-4">
      <div className="space-y-1.5">
        <p className="break-words text-sm text-[#334155]">{draft ? "Viết lại sẽ nhắm tới" : "Nhắm tới"}: <span className="font-medium">{job.label}</span></p>
        <p className={META}>AI chỉ dùng dữ liệu trong hồ sơ của bạn. Muốn đổi tin, chọn lại ở đầu CV.
          {unsaved ? " CV đang có thay đổi chưa lưu, AI sẽ đọc theo bản đã lưu." : ""}</p>
      </div>
      <div className="grid gap-4 md:grid-cols-2">
        <section aria-labelledby="ai-write-current" className="rounded-xl border border-[#E2E8F0] p-4">
          <h3 id="ai-write-current" className="mb-2 text-sm font-semibold text-[#475569]">Hiện tại</h3>
          <p className="whitespace-pre-line break-words text-sm text-[#334155]">{target.current ?? "Chưa có nội dung."}</p>
        </section>
        <section aria-labelledby="ai-write-proposal" aria-busy={busy === "write"} className="rounded-xl border border-[#B4232D]/40 bg-[#FFF8F8] p-4">
          <h3 id="ai-write-proposal" className="mb-2 flex flex-wrap items-center gap-2 text-sm font-semibold text-[#B4232D]">
            <Sparkles aria-hidden className="size-4" />AI đề xuất
            {draft && !open ? <span className={`${BADGE} ${STATUS[draft.status].tone}`}>{STATUS[draft.status].label}</span> : null}
          </h3>
          {busy === "write" ? <p role="status" className="text-sm text-[#64748B]">AI đang viết...</p>
            : draft ? <p className="whitespace-pre-line break-words text-sm text-[#334155]"><Highlighted draft={draft} /></p>
            : <p className="text-sm text-[#64748B]">Bấm Viết để AI đề xuất nội dung. CV chỉ đổi khi bạn chọn Dùng bản này.</p>}
        </section>
      </div>
      {draft?.warnings.length && busy !== "write" ? <Alert variant="warning">
        <p className="flex items-center gap-2 font-medium"><TriangleAlert aria-hidden className="size-4 shrink-0" />Không tìm thấy trong hồ sơ, hãy kiểm tra trước khi dùng:</p>
        <ul className="list-disc pl-10">{draft.warnings.map(w => <li key={w.type + w.value}>{w.type === "SKILL" ? "Kỹ năng hoặc tên riêng" : "Con số"}: {w.value}</li>)}</ul>
      </Alert> : null}
      {error ? <Alert variant="destructive">{error}</Alert> : null}
      <div className="flex flex-wrap justify-end gap-2">
        {draft && open ? <Button variant="outline" className={SECONDARY_CTA} disabled={busy !== null} onClick={() => void discard(draft.id)}><X aria-hidden />Bỏ</Button> : null}
        <Button variant={draft ? "outline" : "default"} className={draft ? SECONDARY_CTA : PRIMARY_CTA} disabled={busy !== null} onClick={() => void write()}>
          {draft ? <RefreshCw aria-hidden /> : <Sparkles aria-hidden />}{busy === "write" ? "Đang viết..." : draft ? "Viết lại" : "Viết"}</Button>
        {draft && open ? <Button className={PRIMARY_CTA} disabled={busy !== null} onClick={() => void accept(draft.id)}>
          <Check aria-hidden />{busy === "accept" ? "Đang lưu..." : "Dùng bản này"}</Button> : null}
      </div>
    </div>
  </FormDialog>;
}

/** Tô vàng các chi tiết bị cảnh báo; so nguyên từ để "3" không tô vào "30". */
function Highlighted({ draft }: { draft: CvAiDraft }) {
  if (!draft.warnings.length) return draft.output;
  const values = draft.warnings.map(w => w.value).sort((a, b) => b.length - a.length).map(v => v.replace(/[.*+?^${}()|[\]\\]/g, "\\$&"));
  const parts = draft.output.split(new RegExp(`(?<![\\p{L}\\d])(${values.join("|")})(?![\\p{L}\\d])`, "giu"));
  // split có nhóm bắt: phần tử lẻ là đoạn khớp.
  return parts.map((part, i) => i % 2 ? <mark key={i} className="rounded bg-[#FDE68A] px-0.5 text-[#92400E]">{part}</mark> : part);
}

export function AiDraftHistory({ cv, version, onOpen }: { cv: CvDetail; version: number; onOpen: (draft: CvAiDraft) => void }) {
  const [drafts, setDrafts] = React.useState<CvAiDraft[]>([]);
  const [error, setError] = React.useState<string | null>(null);
  React.useEffect(() => {
    let ignore = false;
    cvService.aiDrafts(cv.id).then(list => { if (!ignore) { setDrafts(list); setError(null); } })
      .catch(err => { if (!ignore) setError(getErrorMessage(err, "Không thể tải lịch sử AI viết.")); });
    return () => { ignore = true; };
  }, [cv.id, version]);
  if (error) return <p className={META} role="alert">{error}</p>;
  if (!drafts.length) return null;
  return <details className="rounded-xl border border-[#E2E8F0] p-3">
    <summary className="cursor-pointer text-sm font-medium">Lịch sử AI viết ({drafts.length})</summary>
    <ul className="mt-2 max-h-80 space-y-2 overflow-y-auto">{drafts.map(d => <li key={d.id} className="flex items-start gap-3 border-t border-[#E2E8F0] pt-2">
      <div className="min-w-0 flex-1">
        <p className="break-words text-sm font-medium">{aiTarget(cv, d.projectId).title} <span className={`${BADGE} ${STATUS[d.status].tone}`}>{STATUS[d.status].label}</span></p>
        <p className={META}>{new Date(d.createdAt).toLocaleString("vi-VN")}{d.warnings.length ? ` · ${d.warnings.length} cảnh báo` : ""}</p>
        <p className="line-clamp-2 text-xs text-[#475569]">{d.output}</p>
      </div>
      <Button variant="outline" className={SECONDARY_CTA} onClick={() => onOpen(d)}>Xem</Button>
    </li>)}</ul>
  </details>;
}
