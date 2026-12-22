"use client";

import { useMemo, useState, type FormEvent } from "react";
import { AlertCircle, ArrowDown, ArrowUp, CheckCircle2, ClipboardList, Copy, Inbox, Lock, Pencil, Plus, Power, Trash2, X } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { useDeleteTemplate, useSaveTemplate, useSkillCatalogAdmin, useTemplates } from "@/hooks/use-admin";
import type { EvaluationContext, EvaluationTemplate, TemplatePayload } from "@/interface/admin";
import type { Skill } from "@/interface/skill";
import { CONTEXT_LABEL, errorText, formatNumber } from "./admin-format";
import "./admin.css";

type Draft = {
  name: string;
  position: string;
  context: EvaluationContext;
  active: boolean;
  criteria: { key: string; skillCode: string; description: string; weight: string }[];
};
type Editing = { mode: "create" } | { mode: "edit"; template: EvaluationTemplate } | { mode: "copy"; template: EvaluationTemplate };

const CONTEXT_OPTIONS = (Object.keys(CONTEXT_LABEL) as EvaluationContext[]).map(value => ({ value, label: CONTEXT_LABEL[value] }));
let keySeq = 0;
const newKey = () => `c${++keySeq}`;

function toDraft(template: EvaluationTemplate | null, copy = false): Draft {
  if (!template) return { name: "", position: "", context: "INTERNSHIP", active: true, criteria: [{ key: newKey(), skillCode: "", description: "", weight: "1" }] };
  return {
    name: copy ? `${template.name} (bản sao)` : template.name,
    position: template.position ?? "",
    context: template.context,
    active: copy ? true : template.active,
    criteria: template.criteria.map(c => ({ key: newKey(), skillCode: c.skillCode, description: c.description, weight: String(c.weight) })),
  };
}

function payloadOf(draft: Draft, reason: string): TemplatePayload {
  return {
    name: draft.name.trim(),
    position: draft.position.trim() || null,
    context: draft.context,
    active: draft.active,
    criteria: draft.criteria.map(c => ({ skillCode: c.skillCode, description: c.description.trim(), weight: Number(c.weight) })),
    reason: reason.trim() || undefined,
  };
}

/**
 * Mẫu phiếu đánh giá (NT-12) của assessment-service, mentor dùng khi chấm (DG-01).
 * Phiếu đã chấm trỏ tới từng tiêu chí, nên mẫu đã có phiếu chỉ sửa được tên, vị trí, bật/tắt; đổi tiêu chí thì nhân bản.
 */
export function AdminTemplates() {
  const templates = useTemplates();
  const catalog = useSkillCatalogAdmin();
  const [context, setContext] = useState<EvaluationContext | "">("");
  const [editing, setEditing] = useState<Editing | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  const all = useMemo(() => templates.data ?? [], [templates.data]);
  const skillByCode = useMemo(() => new Map((catalog.data ?? []).map(skill => [skill.code, skill])), [catalog.data]);
  const visible = all.filter(t => !context || t.context === context);
  const tabs: { value: EvaluationContext | ""; label: string }[] = [{ value: "", label: "Tất cả" }, ...CONTEXT_OPTIONS];

  const open = (next: Editing) => { setEditing(next); setNotice(null); window.scrollTo({ top: 0, behavior: "smooth" }); };
  const done = (message: string) => { setEditing(null); setNotice(message); };

  return <div className="adm">
    <TaskBanner eyebrow="Danh mục" title="Mẫu phiếu đánh giá" illustration="interviews" compact
      description="Tiêu chí mentor dùng khi chấm thực tập và phỏng vấn. Mỗi tiêu chí gắn một kỹ năng; trọng số là tỉ lệ giữa các tiêu chí.">
      <Button data-primary onClick={() => open({ mode: "create" })}><Plus aria-hidden="true" />Thêm mẫu phiếu</Button>
    </TaskBanner>

    {notice && <p role="status" className="adm-note" data-tone="success"><CheckCircle2 aria-hidden="true" />{notice}</p>}

    {editing && <TemplateEditor key={editing.mode === "create" ? "create" : `${editing.mode}-${editing.template.id}`} editing={editing}
      skills={catalog.data ?? []} skillByCode={skillByCode} onCancel={() => setEditing(null)} onDone={done}
      onCopy={template => open({ mode: "copy", template })} />}

    <div className="adm-tabs" role="tablist" aria-label="Lọc theo bối cảnh">
      {tabs.map(tab => <button key={tab.value || "all"} type="button" role="tab" className="adm-tab" aria-selected={context === tab.value}
        onClick={() => setContext(tab.value)}>{tab.label}<span>{tab.value ? all.filter(t => t.context === tab.value).length : all.length}</span></button>)}
    </div>

    {templates.error ? <div role="alert" className="adm-panel adm-panel-body"><p>{errorText(templates.error)}</p><Button variant="outline" className="mt-3" onClick={() => templates.refetch()}>Thử lại</Button></div>
      : templates.isPending ? <div className="h-64 rounded-xl bg-[var(--surface-border)] motion-safe:animate-pulse" role="status" aria-label="Đang tải" />
      : visible.length === 0 ? <p className="adm-empty flex-wrap adm-panel px-5"><Inbox aria-hidden="true" />Chưa có mẫu phiếu nào.{" "}
          {context ? <Button variant="link" onClick={() => setContext("")}>Xem tất cả</Button>
          : <Button variant="link" onClick={() => open({ mode: "create" })}>Tạo mẫu đầu tiên</Button>}
        </p>
      : <div className="adm-templates">{visible.map(template => <TemplateCard key={template.id} template={template} skillByCode={skillByCode}
          onEdit={() => open({ mode: "edit", template })} onCopy={() => open({ mode: "copy", template })} onDone={done} />)}</div>}
  </div>;
}

function TemplateCard({ template, skillByCode, onEdit, onCopy, onDone }: {
  template: EvaluationTemplate; skillByCode: Map<string, Skill>; onEdit(): void; onCopy(): void; onDone(message: string): void;
}) {
  const [confirm, setConfirm] = useState<"toggle" | "remove" | null>(null);
  const totalWeight = template.criteria.reduce((sum, c) => sum + Number(c.weight), 0);

  return <article className="adm-panel adm-template" data-inactive={template.active ? undefined : ""} aria-label={template.name}>
    <div className="adm-panel-head">
      <div className="grid gap-1.5">
        <h2><ClipboardList aria-hidden="true" />{template.name}</h2>
        <div className="adm-meta">
          <span className="adm-badge" data-tone="info">{CONTEXT_LABEL[template.context]}</span>
          <span className="adm-badge" data-tone={template.active ? "active" : "muted"}>{template.active ? "Đang dùng" : "Đã tắt"}</span>
          {template.inUse && <span className="adm-badge" data-tone="pending"><Lock aria-hidden="true" />Đã có phiếu chấm</span>}
          <span className="adm-muted">{template.position ? `Vị trí: ${template.position}` : "Dùng chung mọi vị trí"}</span>
        </div>
      </div>
      <div className="adm-actions flex-wrap">
        <button type="button" className="adm-btn" onClick={onEdit}><Pencil aria-hidden="true" />Sửa</button>
        <button type="button" className="adm-btn" onClick={onCopy}><Copy aria-hidden="true" />Nhân bản</button>
        <button type="button" className="adm-btn" data-tone={template.active ? undefined : "success"} aria-expanded={confirm === "toggle"}
          onClick={() => setConfirm(confirm === "toggle" ? null : "toggle")}><Power aria-hidden="true" />{template.active ? "Tắt" : "Bật"}</button>
        {!template.inUse && <button type="button" className="adm-btn" data-tone="danger" aria-expanded={confirm === "remove"}
          onClick={() => setConfirm(confirm === "remove" ? null : "remove")}><Trash2 aria-hidden="true" />Xoá</button>}
      </div>
    </div>
    <div className="adm-panel-body grid gap-3">
      {confirm && <ConfirmTemplate template={template} mode={confirm} onCancel={() => setConfirm(null)} onDone={message => { setConfirm(null); onDone(message); }} />}
      <ol className="adm-criteria" aria-label="Tiêu chí">
        {template.criteria.map(c => <li key={c.id} className="adm-criterion">
          <strong>{skillByCode.get(c.skillCode)?.name ?? c.skillCode} <span className="adm-code ml-1">{c.skillCode}</span></strong>
          <span className="adm-criterion-share" title={`Trọng số ${formatNumber(Number(c.weight))}`}>{totalWeight ? `${formatNumber((Number(c.weight) / totalWeight) * 100)}%` : "–"}</span>
          <p>{c.description}</p>
        </li>)}
      </ol>
    </div>
  </article>;
}

function ConfirmTemplate({ template, mode, onCancel, onDone }: { template: EvaluationTemplate; mode: "toggle" | "remove"; onCancel(): void; onDone(message: string): void }) {
  const save = useSaveTemplate();
  const remove = useDeleteTemplate();
  const [reason, setReason] = useState("");
  const busy = save.isPending || remove.isPending;
  const error = save.error ?? remove.error;
  const id = `tpl-reason-${template.id}`;

  function submit(event: FormEvent) {
    event.preventDefault();
    if (mode === "toggle") {
      const payload = payloadOf({ ...toDraft(template), active: !template.active }, reason);
      save.mutate({ id: template.id, payload }, { onSuccess: saved => onDone(saved.active ? `Đã bật mẫu ${saved.name}.` : `Đã tắt mẫu ${saved.name}; mentor không chọn được mẫu này nữa.`) });
    } else {
      remove.mutate({ id: template.id, reason: reason.trim() || undefined }, { onSuccess: result => onDone(result.message) });
    }
  }

  return <form className="adm-subpanel" onSubmit={submit}>
    <p className="adm-note" data-tone={mode === "remove" ? "warn" : undefined}><AlertCircle aria-hidden="true" />
      {mode === "remove" ? `Xoá hẳn mẫu ${template.name} cùng các tiêu chí.` : template.active ? "Tắt mẫu: mentor không chọn được khi tạo phiếu mới; phiếu đã chấm giữ nguyên." : "Bật lại để mentor chọn được mẫu này."}</p>
    <label className="adm-label" htmlFor={id}>Lý do <span className="adm-hint">(không bắt buộc, ghi vào lịch sử)</span>
      <input id={id} className="adm-input" value={reason} maxLength={500} onChange={event => setReason(event.target.value)} autoFocus /></label>
    {error && <p role="alert" className="adm-error">{errorText(error)}</p>}
    <div className="adm-form-actions">
      <button type="button" className="adm-btn" onClick={onCancel} disabled={busy}>Huỷ</button>
      <button type="submit" className="adm-btn" data-tone={mode === "remove" ? "danger" : "primary"} disabled={busy}>
        {busy ? "Đang lưu…" : mode === "remove" ? "Xoá mẫu phiếu" : template.active ? "Tắt mẫu" : "Bật mẫu"}</button>
    </div>
  </form>;
}

function TemplateEditor({ editing, skills, skillByCode, onCancel, onDone, onCopy }: {
  editing: Editing; skills: Skill[]; skillByCode: Map<string, Skill>; onCancel(): void; onDone(message: string): void; onCopy(template: EvaluationTemplate): void;
}) {
  const save = useSaveTemplate();
  const source = editing.mode === "create" ? null : editing.template;
  const [draft, setDraft] = useState<Draft>(() => toDraft(source, editing.mode === "copy"));
  const [reason, setReason] = useState("");
  const locked = editing.mode === "edit" && editing.template.inUse;
  const title = editing.mode === "create" ? "Thêm mẫu phiếu" : editing.mode === "copy" ? "Nhân bản mẫu phiếu" : `Sửa mẫu: ${editing.template.name}`;

  const used = new Set(draft.criteria.map(c => c.skillCode).filter(Boolean));
  const totalWeight = draft.criteria.reduce((sum, c) => sum + (Number(c.weight) || 0), 0);
  const invalid = !draft.name.trim() || draft.criteria.length === 0
    || draft.criteria.some(c => !c.skillCode || !c.description.trim() || !(Number(c.weight) > 0));

  const setCriterion = (key: string, patch: Partial<Draft["criteria"][number]>) =>
    setDraft(prev => ({ ...prev, criteria: prev.criteria.map(c => c.key === key ? { ...c, ...patch } : c) }));
  const move = (index: number, delta: number) => setDraft(prev => {
    const next = [...prev.criteria];
    const [item] = next.splice(index, 1);
    next.splice(index + delta, 0, item);
    return { ...prev, criteria: next };
  });

  function submit(event: FormEvent) {
    event.preventDefault();
    if (invalid) return;
    save.mutate({ id: editing.mode === "edit" ? editing.template.id : null, payload: payloadOf(draft, reason) }, {
      onSuccess: saved => onDone(editing.mode === "edit" ? `Đã lưu mẫu ${saved.name}.` : `Đã thêm mẫu ${saved.name}. Mentor chọn được ngay khi tạo phiếu.`),
    });
  }

  return <form className="adm-panel" onSubmit={submit} aria-label={title}>
    <div className="adm-panel-head"><h2><ClipboardList aria-hidden="true" />{title}</h2>
      <button type="button" className="adm-btn" onClick={onCancel} aria-label="Đóng"><X aria-hidden="true" /></button></div>
    <div className="adm-panel-body grid gap-4">
      <div className="adm-fields" data-cols="3">
        <label className="adm-label">Tên mẫu phiếu
          <input className="adm-input" value={draft.name} maxLength={255} required autoFocus placeholder="VD: Java Backend – Thực tập"
            onChange={event => setDraft({ ...draft, name: event.target.value })} /></label>
        <label className="adm-label">Vị trí áp dụng <span className="adm-hint">(để trống nếu dùng chung)</span>
          <input className="adm-input" value={draft.position} maxLength={255} placeholder="VD: Java Backend"
            onChange={event => setDraft({ ...draft, position: event.target.value })} /></label>
        <div className="adm-label"><span id="tpl-context-label">Bối cảnh</span>
          <SelectMenu value={draft.context} onValueChange={value => setDraft({ ...draft, context: value as EvaluationContext })}
            options={CONTEXT_OPTIONS} aria-label="Bối cảnh" disabled={locked} /></div>
      </div>
      <label className="adm-check"><input type="checkbox" checked={draft.active} onChange={event => setDraft({ ...draft, active: event.target.checked })} />
        Đang dùng (mentor chọn được khi tạo phiếu)</label>

      <section className="grid gap-3" aria-label="Tiêu chí">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h3 className="text-sm font-bold text-[var(--heading)]">Tiêu chí <span className="adm-muted font-normal">· {draft.criteria.length}/50</span></h3>
          {!locked && <button type="button" className="adm-btn" disabled={draft.criteria.length >= 50}
            onClick={() => setDraft({ ...draft, criteria: [...draft.criteria, { key: newKey(), skillCode: "", description: "", weight: "1" }] })}><Plus aria-hidden="true" />Thêm tiêu chí</button>}
        </div>
        {locked && <div className="adm-note" data-tone="warn"><Lock aria-hidden="true" /><span>Mẫu đã được dùng để chấm nên không đổi được tiêu chí và bối cảnh.{" "}
          <button type="button" className="adm-link inline min-h-0 p-0" onClick={() => onCopy(editing.template)}>Nhân bản thành mẫu mới</button> để thay tiêu chí, rồi tắt mẫu này.</span></div>}
        {draft.criteria.map((c, index) => {
          const options = skills.filter(skill => skill.code === c.skillCode || (skill.active !== false && !used.has(skill.code)))
            .map(skill => ({ value: skill.code, label: `${skill.name} · ${skill.group}`, textValue: skill.name }));
          if (c.skillCode && !skillByCode.has(c.skillCode)) options.unshift({ value: c.skillCode, label: c.skillCode, textValue: c.skillCode });
          const share = totalWeight > 0 ? (Number(c.weight) || 0) / totalWeight * 100 : 0;
          return <div key={c.key} className="adm-criterion-edit">
            <div className="adm-label"><span>Kỹ năng {index + 1}</span>
              <SelectMenu value={c.skillCode} onValueChange={value => setCriterion(c.key, { skillCode: value })} options={options}
                placeholder="Chọn kỹ năng" aria-label={`Kỹ năng của tiêu chí ${index + 1}`} disabled={locked} /></div>
            <label className="adm-label">Mô tả
              <input className="adm-input" value={c.description} maxLength={500} disabled={locked} placeholder="Mentor chấm dựa trên điều gì"
                onChange={event => setCriterion(c.key, { description: event.target.value })} /></label>
            <label className="adm-label">Trọng số <span className="adm-hint">{formatNumber(share)}%</span>
              <input className="adm-input" type="number" inputMode="decimal" min={0.01} max={100} step="0.01" value={c.weight} disabled={locked}
                onChange={event => setCriterion(c.key, { weight: event.target.value })} /></label>
            {!locked && <div className="adm-actions">
              <button type="button" className="adm-btn" aria-label={`Đưa tiêu chí ${index + 1} lên`} disabled={index === 0} onClick={() => move(index, -1)}><ArrowUp aria-hidden="true" /></button>
              <button type="button" className="adm-btn" aria-label={`Đưa tiêu chí ${index + 1} xuống`} disabled={index === draft.criteria.length - 1} onClick={() => move(index, 1)}><ArrowDown aria-hidden="true" /></button>
              <button type="button" className="adm-btn" data-tone="danger" aria-label={`Xoá tiêu chí ${index + 1}`} disabled={draft.criteria.length === 1}
                onClick={() => setDraft({ ...draft, criteria: draft.criteria.filter(item => item.key !== c.key) })}><Trash2 aria-hidden="true" /></button>
            </div>}
          </div>;
        })}
      </section>

      <label className="adm-label">Lý do <span className="adm-hint">(không bắt buộc, ghi vào lịch sử)</span>
        <input className="adm-input" value={reason} maxLength={500} onChange={event => setReason(event.target.value)} /></label>
      {save.error && <p role="alert" className="adm-note" data-tone="error"><AlertCircle aria-hidden="true" />{errorText(save.error)}</p>}
      <div className="adm-form-actions">
        <button type="button" className="adm-btn" onClick={onCancel} disabled={save.isPending}>Huỷ</button>
        <button type="submit" className="adm-btn" data-tone="primary" disabled={invalid || save.isPending}>{save.isPending ? "Đang lưu…" : editing.mode === "edit" ? "Lưu mẫu phiếu" : "Thêm mẫu phiếu"}</button>
      </div>
    </div>
  </form>;
}
