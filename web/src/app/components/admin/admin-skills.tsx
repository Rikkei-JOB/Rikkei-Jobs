"use client";

import { useMemo, useState, type FormEvent } from "react";
import { AlertCircle, CheckCircle2, Pencil, Plus, Power, Search, Sparkles, Trash2, X } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { useAdminSkills, useCreateSkill, useDeleteSkill, useUpdateSkill } from "@/hooks/use-admin";
import type { AdminSkill } from "@/interface/admin";
import { normalizeText } from "@/services/job-board.service";
import { errorText, fieldError } from "./admin-format";
import "./admin.css";

type StatusFilter = "" | "active" | "inactive";
const STATUS_OPTIONS = [
  { value: "", label: "Mọi trạng thái" },
  { value: "active", label: "Đang dùng" },
  { value: "inactive", label: "Đã tắt" },
];

/**
 * Danh mục kỹ năng dùng chung cho JD, hồ sơ năng lực, độ khớp và đồng bộ LMS (NT-12).
 * Mã không đổi sau khi tạo. Kỹ năng đã có dữ liệu không xoá được, chỉ tắt: không chọn mới được nhưng dữ liệu cũ giữ nguyên.
 */
export function AdminSkills() {
  const skills = useAdminSkills();
  const [group, setGroup] = useState<string | null>(null);
  const [status, setStatus] = useState<StatusFilter>("");
  const [q, setQ] = useState("");
  const [adding, setAdding] = useState(false);
  const [editing, setEditing] = useState<{ id: string; mode: "edit" | "remove" | "toggle" } | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const all = useMemo(() => skills.data ?? [], [skills.data]);
  const groups = useMemo(() => {
    const counts = new Map<string, number>();
    for (const skill of all) counts.set(skill.group, (counts.get(skill.group) ?? 0) + 1);
    return [...counts.entries()].sort((a, b) => a[0].localeCompare(b[0], "vi"));
  }, [all]);
  const inactive = all.filter(skill => !skill.active).length;
  const visible = all.filter(skill => (!group || skill.group === group)
    && (!status || (status === "active") === skill.active)
    && (!q.trim() || normalizeText(`${skill.name} ${skill.code}`).includes(normalizeText(q.trim()))));

  const done = (message: string) => { setEditing(null); setAdding(false); setNotice(message); };

  return <div className="adm">
    <TaskBanner eyebrow="Danh mục" title="Danh mục kỹ năng" illustration="applications" compact
      description="Kỹ năng dùng chung cho tin tuyển dụng, hồ sơ năng lực, tính độ khớp và đồng bộ điểm từ LMS.">
      <Button data-primary onClick={() => { setAdding(true); setEditing(null); setNotice(null); }}><Plus aria-hidden="true" />Thêm kỹ năng</Button>
    </TaskBanner>

    {notice && <p role="status" className="adm-note" data-tone="success"><CheckCircle2 aria-hidden="true" />{notice}</p>}

    {adding && <section className="adm-panel" aria-label="Thêm kỹ năng">
      <div className="adm-panel-head"><h2><Sparkles aria-hidden="true" />Thêm kỹ năng mới</h2>
        <button type="button" className="adm-btn" onClick={() => setAdding(false)} aria-label="Đóng"><X aria-hidden="true" /></button></div>
      <div className="adm-panel-body"><SkillForm groups={groups.map(([name]) => name)} onCancel={() => setAdding(false)}
        onDone={skill => done(`Đã thêm kỹ năng ${skill.name}. Kỹ năng mới hiện ngay ở form JD và hồ sơ.`)} /></div>
    </section>}

    <div className="adm-toolbar">
      <label className="adm-search"><Search aria-hidden="true" /><span className="sr-only">Tìm kỹ năng</span>
        <input type="search" value={q} onChange={event => setQ(event.target.value)} placeholder="Tìm theo tên hoặc mã kỹ năng" /></label>
      <div className="w-full sm:w-48"><SelectMenu value={status} onValueChange={value => setStatus(value as StatusFilter)} options={STATUS_OPTIONS}
        aria-label="Lọc theo trạng thái" active={status !== ""} /></div>
      <span className="adm-muted">{visible.length} / {all.length} kỹ năng · {groups.length} nhóm{inactive ? ` · ${inactive} đã tắt` : ""}</span>
    </div>
    <div className="adm-chips" role="group" aria-label="Lọc theo nhóm">
      <button type="button" className="adm-chip" aria-pressed={!group} onClick={() => setGroup(null)}>Tất cả <small>{all.length}</small></button>
      {groups.map(([name, count]) => <button key={name} type="button" className="adm-chip" aria-pressed={group === name} onClick={() => setGroup(name)}>{name} <small>{count}</small></button>)}
    </div>

    {skills.error ? <div role="alert" className="adm-panel adm-panel-body"><p>{errorText(skills.error)}</p><Button variant="outline" className="mt-3" onClick={() => skills.refetch()}>Thử lại</Button></div>
      : skills.isPending ? <div className="h-64 rounded-xl bg-[var(--surface-border)] motion-safe:animate-pulse" role="status" aria-label="Đang tải" />
      : visible.length === 0 ? <p className="adm-panel adm-empty flex-wrap px-5">Không có kỹ năng khớp bộ lọc.{" "}
          {q || group || status ? (
            <Button variant="link" onClick={() => { setQ(""); setGroup(null); setStatus(""); }}>Xóa bộ lọc</Button>
          ) : <Button variant="link" onClick={() => { setAdding(true); setEditing(null); setNotice(null); }}>Tạo kỹ năng đầu tiên</Button>}
        </p>
      : <div className="adm-table-wrap">
        <table className="adm-table">
          <thead><tr><th>Mã</th><th>Tên kỹ năng</th><th>Nhóm</th><th>Trạng thái</th><th><span className="sr-only">Thao tác</span></th></tr></thead>
          <tbody>{visible.map(skill => <SkillRow key={skill.id} skill={skill} groups={groups.map(([name]) => name)}
            mode={editing?.id === skill.id ? editing.mode : null}
            onMode={mode => { setEditing(mode ? { id: skill.id, mode } : null); setAdding(false); setNotice(null); }} onDone={done} />)}
          </tbody>
        </table>
      </div>}
  </div>;
}

function SkillRow({ skill, groups, mode, onMode, onDone }: {
  skill: AdminSkill; groups: string[]; mode: "edit" | "remove" | "toggle" | null;
  onMode(mode: "edit" | "remove" | "toggle" | null): void; onDone(message: string): void;
}) {
  if (mode === "edit") return <tr data-open><td colSpan={5}>
    <SkillForm skill={skill} groups={groups} onCancel={() => onMode(null)} onDone={saved => onDone(`Đã lưu kỹ năng ${saved.name}.`)} />
  </td></tr>;
  return <>
    <tr data-open={mode ? "" : undefined}>
      <td><span className="adm-code">{skill.code}</span></td>
      <td><strong className={skill.active ? "text-[var(--heading)]" : "text-[var(--text-muted)]"}>{skill.name}</strong></td>
      <td>{skill.group}</td>
      <td><div className="adm-meta">
        <span className="adm-badge" data-tone={skill.active ? "active" : "muted"}>{skill.active ? "Đang dùng" : "Đã tắt"}</span>
        {skill.inUse && <span className="adm-badge" data-tone="info" title="Đã có bằng chứng, điểm hoặc ánh xạ nguồn">Có dữ liệu</span>}
      </div></td>
      <td><div className="adm-actions">
        <button type="button" className="adm-btn" onClick={() => onMode("edit")}><Pencil aria-hidden="true" />Sửa</button>
        <button type="button" className="adm-btn" data-tone={skill.active ? undefined : "success"} aria-expanded={mode === "toggle"}
          onClick={() => onMode(mode === "toggle" ? null : "toggle")}><Power aria-hidden="true" />{skill.active ? "Tắt" : "Bật"}</button>
        {!skill.inUse && <button type="button" className="adm-btn" data-tone="danger" aria-expanded={mode === "remove"}
          onClick={() => onMode(mode === "remove" ? null : "remove")}><Trash2 aria-hidden="true" />Xoá</button>}
      </div></td>
    </tr>
    {mode === "toggle" || mode === "remove" ? <tr data-open><td colSpan={5}>
      <ConfirmAction skill={skill} mode={mode} onCancel={() => onMode(null)} onDone={onDone} />
    </td></tr> : null}
  </>;
}

/** Tắt/bật hoặc xoá kèm lý do (không bắt buộc), ghi vào Lịch sử thay đổi. */
function ConfirmAction({ skill, mode, onCancel, onDone }: { skill: AdminSkill; mode: "toggle" | "remove"; onCancel(): void; onDone(message: string): void }) {
  const update = useUpdateSkill();
  const remove = useDeleteSkill();
  const [reason, setReason] = useState("");
  const busy = update.isPending || remove.isPending;
  const error = update.error ?? remove.error;
  const reasonId = `skill-reason-${skill.id}`;

  const text = mode === "toggle"
    ? skill.active ? `Tắt ${skill.name}: không chọn mới được ở form JD và kỹ năng tự khai; bằng chứng, điểm cũ giữ nguyên.` : `Bật lại ${skill.name} để chọn mới được.`
    : skill.inUse ? `${skill.name} đã có dữ liệu nên không xoá hẳn được, hệ thống sẽ tắt kỹ năng.` : `Xoá hẳn ${skill.name} khỏi danh mục.`;

  function submit(event: FormEvent) {
    event.preventDefault();
    if (mode === "toggle") {
      update.mutate({ id: skill.id, payload: { name: skill.name, group: skill.group, active: !skill.active, reason: reason.trim() || undefined } },
        { onSuccess: saved => onDone(saved.active ? `Đã bật kỹ năng ${saved.name}.` : `Đã tắt kỹ năng ${saved.name}.`) });
    } else {
      remove.mutate({ id: skill.id, reason: reason.trim() || undefined }, { onSuccess: result => onDone(result.message) });
    }
  }

  return <form className="adm-inline" onSubmit={submit}>
    <p className="adm-note" data-tone={mode === "remove" ? "warn" : undefined}><AlertCircle aria-hidden="true" />{text}</p>
    <div className="adm-fields" data-cols="2">
      <label className="adm-label" htmlFor={reasonId}>Lý do <span className="adm-hint">(không bắt buộc, ghi vào lịch sử)</span>
        <input id={reasonId} className="adm-input" value={reason} maxLength={500} onChange={event => setReason(event.target.value)} autoFocus /></label>
      <div className="adm-form-actions self-end">
        <button type="button" className="adm-btn" onClick={onCancel} disabled={busy}>Huỷ</button>
        <button type="submit" className="adm-btn" data-tone={mode === "remove" ? "danger" : "primary"} disabled={busy}>
          {busy ? "Đang lưu…" : mode === "toggle" ? (skill.active ? "Tắt kỹ năng" : "Bật kỹ năng") : skill.inUse ? "Tắt kỹ năng" : "Xoá kỹ năng"}</button>
      </div>
    </div>
    {error && <p role="alert" className="adm-error flex items-center gap-1.5"><AlertCircle className="size-4" aria-hidden="true" />{errorText(error)}</p>}
  </form>;
}

function SkillForm({ skill, groups, onCancel, onDone }: { skill?: AdminSkill; groups: string[]; onCancel(): void; onDone(skill: AdminSkill): void }) {
  const create = useCreateSkill();
  const update = useUpdateSkill();
  const [code, setCode] = useState(skill?.code ?? "");
  const [name, setName] = useState(skill?.name ?? "");
  const [group, setGroup] = useState(skill?.group ?? "");
  const [reason, setReason] = useState("");
  const pending = create.isPending || update.isPending;
  const error = create.error ?? update.error;
  const codeValid = /^[A-Za-z0-9_]{2,100}$/.test(code.trim());
  const valid = (skill || codeValid) && name.trim() && group.trim();
  const key = skill?.id ?? "new";

  function submit(event: FormEvent) {
    event.preventDefault();
    if (!valid) return;
    const common = { name: name.trim(), group: group.trim(), reason: reason.trim() || undefined };
    if (skill) update.mutate({ id: skill.id, payload: common }, { onSuccess: onDone });
    else create.mutate({ code: code.trim().toUpperCase(), ...common }, { onSuccess: onDone });
  }

  return <form className="adm-inline" onSubmit={submit}>
    <div className="adm-fields" data-cols="4">
      <label className="adm-label">Mã kỹ năng
        <input className="adm-input font-mono" value={code} disabled={Boolean(skill)} maxLength={100} placeholder="VD: KOTLIN"
          onChange={event => setCode(event.target.value.toUpperCase().replace(/[^A-Z0-9_]/g, ""))} aria-invalid={!skill && code !== "" && !codeValid || undefined} />
        {fieldError(error, "code") && <span className="adm-field-error">{fieldError(error, "code")}</span>}</label>
      <label className="adm-label">Tên hiển thị<input className="adm-input" value={name} maxLength={255} placeholder="VD: Kotlin" onChange={event => setName(event.target.value)} autoFocus />
        {fieldError(error, "name") && <span className="adm-field-error">{fieldError(error, "name")}</span>}</label>
      <label className="adm-label">Nhóm<input className="adm-input" list={`groups-${key}`} value={group} maxLength={100} placeholder="Chọn hoặc nhập nhóm mới" onChange={event => setGroup(event.target.value)} />
        <datalist id={`groups-${key}`}>{groups.map(item => <option key={item} value={item} />)}</datalist></label>
      <label className="adm-label">Lý do <span className="adm-hint">(không bắt buộc)</span>
        <input className="adm-input" value={reason} maxLength={500} onChange={event => setReason(event.target.value)} /></label>
    </div>
    <div className="adm-form-actions">
      <button type="button" className="adm-btn" onClick={onCancel} disabled={pending}>Huỷ</button>
      <button type="submit" className="adm-btn" data-tone="primary" disabled={!valid || pending}>{pending ? "Đang lưu…" : skill ? "Lưu" : "Thêm kỹ năng"}</button>
    </div>
    {skill ? <p className="adm-muted">Mã kỹ năng không đổi được vì tin tuyển dụng, điểm kỹ năng và dữ liệu đồng bộ đang tham chiếu tới.</p>
      : <p className="adm-muted">Mã viết hoa, chỉ gồm chữ, số và gạch dưới; không đổi được sau khi tạo.</p>}
    {error && !fieldError(error, "code") && !fieldError(error, "name") && <p role="alert" className="adm-error flex items-center gap-1.5"><AlertCircle className="size-4" aria-hidden="true" />{errorText(error)}</p>}
  </form>;
}
