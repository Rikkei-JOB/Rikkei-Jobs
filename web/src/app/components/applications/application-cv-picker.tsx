"use client";

import Link from "next/link";
import { useCallback, useEffect, useRef, useState } from "react";
import { FileText, FolderOpen, Upload, Trash2, Eye, CircleAlert } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { Tabs, TabsList, TabsTrigger, TabsContent } from "@/app/components/ui/tabs";
import { useAuthStore } from "@/hooks/use-auth-store";
import type { CvChoice, UploadedCvChoice } from "@/interface/application";
import { listApplicationCvs, listUploadedCvs, uploadApplicationCv, deleteUploadedCv, downloadApplicationCv } from "@/services/application-cv.service";
import { ApiError, getErrorMessage } from "@/services/api";
import { CvPdfPreview } from "@/app/components/cv/cv-pdf-preview";

interface Props {
  value: string; onChange(id: string): void; disabled: boolean; onBusyChange(busy: boolean): void;
  initialSystemCvId?: string;
  systemCvsHref: string;
  onVisitSystemCvs(): void;
}
const maxBytes = 5 * 1024 * 1024;
const size = (bytes: number) => bytes < 1024 * 1024 ? `${Math.max(1, Math.ceil(bytes / 1024))} KB` : `${(bytes / 1024 / 1024).toFixed(1)} MB`;
const date = (value: string) => new Intl.DateTimeFormat("vi-VN", { timeZone: "Asia/Ho_Chi_Minh" }).format(new Date(value));

export function ApplicationCvPicker({ value, onChange, disabled, onBusyChange, initialSystemCvId, systemCvsHref, onVisitSystemCvs }: Props) {
  const [tab, setTab] = useState("system");
  const [system, setSystem] = useState<CvChoice[]>([]);
  const [saved, setSaved] = useState<UploadedCvChoice[]>([]);
  const [systemLoading, setSystemLoading] = useState(true);
  const [savedLoading, setSavedLoading] = useState(true);
  const [systemError, setSystemError] = useState("");
  const [savedError, setSavedError] = useState("");
  const [error, setError] = useState("");
  const [file, setFile] = useState<File | null>(null);
  const [busy, setBusy] = useState(false);
  const [uncertain, setUncertain] = useState(false);
  const [confirmDelete, setConfirmDelete] = useState("");
  const [preview, setPreview] = useState<{ id: string; url: string; blob: Blob } | null>(null);
  const input = useRef<HTMLInputElement>(null);
  const savedTab = useRef<HTMLButtonElement>(null);
  const savedPanel = useRef<HTMLDivElement>(null);
  const mounted = useRef(false);
  const locked = useRef(false);
  const savedVersion = useRef(0);
  const pendingSystemCv = useRef(initialSystemCvId);
  const [token] = useState(() => useAuthStore.getState().token);
  const alive = () => mounted.current && token === useAuthStore.getState().token;
  const blocked = disabled || busy;
  const loadSystemChoices = useCallback((items: CvChoice[]) => {
    setSystem(items);
    const id = pendingSystemCv.current;
    pendingSystemCv.current = undefined;
    if (id && items.some(cv => cv.id === id)) onChange(id);
  }, [onChange]);

  useEffect(() => {
    mounted.current = true;
    let active = true;
    const current = () => active && token === useAuthStore.getState().token;
    const version = savedVersion.current;
    queueMicrotask(() => {
      if (!current()) return;
      listApplicationCvs().then(items => { if (current()) loadSystemChoices(items); })
        .catch(err => { if (current()) setSystemError(getErrorMessage(err, "Không tải được CV hệ thống.")); })
        .finally(() => { if (current()) setSystemLoading(false); });
      listUploadedCvs().then(items => { if (current() && version === savedVersion.current) setSaved(items); })
        .catch(err => { if (current() && version === savedVersion.current) setSavedError(getErrorMessage(err, "Không tải được thư viện CV.")); })
        .finally(() => { if (current() && version === savedVersion.current) setSavedLoading(false); });
    });
    return () => { active = false; mounted.current = false; };
  }, [loadSystemChoices, token]);
  useEffect(() => () => { if (preview) URL.revokeObjectURL(preview.url); }, [preview]);

  async function reload(source: "system" | "saved") {
    if (locked.current || disabled) return;
    locked.current = true;
    onChange("");
    if (source === "system") { setSystemLoading(true); setSystemError(""); }
    else { setSavedLoading(true); setSavedError(""); }
    if (source === "saved") savedVersion.current++;
    try {
      if (source === "system") { const items = await listApplicationCvs(); if (alive()) loadSystemChoices(items); }
      else {
        const items = await listUploadedCvs();
        if (alive()) { setSaved(items); if (uncertain) { setUncertain(false); setTab("saved"); setFile(null); setError(""); requestAnimationFrame(() => savedTab.current?.focus()); } }
      }
    } catch (err) {
      if (alive()) (source === "system" ? setSystemError : setSavedError)(getErrorMessage(err, "Không tải được danh sách CV."));
    } finally {
      locked.current = false;
      if (alive()) { if (source === "system") setSystemLoading(false); else setSavedLoading(false); }
    }
  }
  function chooseFiles(files: File[]) {
    if (blocked || uncertain) return;
    onChange(""); setFile(null); setError("");
    if (files.length !== 1) { setError("Vui lòng chọn một tệp CV mỗi lần."); return; }
    const selected = files[0];
    if (!selected.size || selected.size > maxBytes) { setError("Chọn tệp không rỗng, tối đa 5MB."); return; }
    if (!selected.name.toLowerCase().endsWith(".pdf") || (selected.type && selected.type !== "application/pdf")) {
      setError("CV phải là tệp PDF."); return;
    }
    setFile(selected);
  }
  async function mutate(action: "upload" | "delete" | "preview", id?: string) {
    if (locked.current || blocked || !alive() || (action === "upload" && (!file || uncertain))) return;
    locked.current = true; setBusy(true); onBusyChange(true); setError("");
    try {
      if (action === "upload" && file) {
        const cv = await uploadApplicationCv(file);
        if (alive()) { savedVersion.current++; setSaved(items => [cv, ...items.filter(item => item.id !== cv.id)]); setSavedError(""); setSavedLoading(false); setTab("saved"); onChange(cv.id); setFile(null); requestAnimationFrame(() => savedPanel.current?.querySelector<HTMLInputElement>("input:checked")?.focus()); }
      } else if (action === "delete" && id) {
        await deleteUploadedCv(id);
        if (alive()) { savedVersion.current++; setSaved(items => items.filter(item => item.id !== id)); if (value === id) onChange(""); setConfirmDelete(""); if (preview?.id === id) setPreview(null); requestAnimationFrame(() => savedTab.current?.focus()); }
      } else if (action === "preview" && id) {
        const blob = await downloadApplicationCv(id);
        if (alive()) setPreview({ id, blob, url: URL.createObjectURL(new Blob([blob], { type: "application/pdf" })) });
      }
    } catch (err) {
      if (alive()) {
        setError(getErrorMessage(err, "Không thực hiện được thao tác. Vui lòng thử lại."));
        if (action === "upload" && err instanceof ApiError && err.status === 0) setUncertain(true);
        if (action === "delete" && err instanceof ApiError && err.status === 404) { setSaved(items => items.filter(item => item.id !== id)); if (value === id) onChange(""); setConfirmDelete(""); }
      }
    } finally { locked.current = false; if (alive()) { setBusy(false); onBusyChange(false); } }
  }
  function empty(message: string, uploaded = false) {
    return <div className="apply-cv-empty"><CircleAlert aria-hidden="true" /><div><p>{message}</p>{uploaded
      ? <button type="button" disabled={blocked} onClick={() => { setTab("upload"); onChange(""); }} className="career-text-link">Tải CV từ máy</button>
      : <Link href={systemCvsHref} onNavigate={onVisitSystemCvs} className="career-text-link">Tạo CV</Link>}</div></div>;
  }

  return <section aria-labelledby="apply-cv-heading" className="apply-cv-picker">
    <h3 id="apply-cv-heading"><FileText aria-hidden="true" />CV ứng tuyển <span aria-hidden="true">*</span><span className="sr-only">bắt buộc</span></h3>
    <Tabs value={tab} onValueChange={next => {
      if (blocked) return;
      pendingSystemCv.current = undefined;
      setTab(String(next)); onChange(""); setError(""); setConfirmDelete("");
    }}>
      <TabsList className="apply-cv-tabs" aria-label="Nguồn CV">
        <TabsTrigger value="system" disabled={blocked}><FileText aria-hidden="true" />CV hệ thống</TabsTrigger>
        <TabsTrigger ref={savedTab} value="saved" disabled={blocked}><FolderOpen aria-hidden="true" />CV đã tải</TabsTrigger>
        <TabsTrigger value="upload" disabled={blocked}><Upload aria-hidden="true" />Tải CV mới</TabsTrigger>
      </TabsList>
      <TabsContent value="system">
        {systemLoading ? <p role="status">Đang tải CV…</p> : systemError ? <div role="alert"><p>{systemError}</p><Button type="button" variant="outline" onClick={() => void reload("system")} disabled={blocked}>Tải lại CV</Button></div>
          : !system.length ? empty("Bạn chưa có CV để ứng tuyển.") : <>
            <fieldset className="apply-cv-options">
              <legend className="sr-only">Chọn CV hệ thống</legend>
              {system.map(cv => {
                const selected = value === cv.id;
                const cvPreview = selected && preview?.id === cv.id ? preview : null;
                return <div key={cv.id}>
                  <label className="apply-cv-option">
                    <input type="radio" name="application-cv" value={cv.id} checked={selected}
                      onChange={() => { onChange(cv.id); setPreview(null); setError(""); }} disabled={blocked} aria-label={cv.name} />
                    <span><strong>{cv.name}</strong>{cv.targetPosition && <small>{cv.targetPosition}</small>}</span><FileText aria-hidden="true" />
                  </label>
                  {selected && <div className="apply-cv-actions">
                    <button type="button" disabled={blocked} aria-expanded={Boolean(cvPreview)}
                      onClick={() => cvPreview ? setPreview(null) : void mutate("preview", cv.id)}>
                      <Eye aria-hidden="true" />{cvPreview ? "Ẩn bản xem trước" : "Xem trước CV"}
                    </button>
                    {cvPreview && <a href={cvPreview.url} target="_blank" rel="noopener noreferrer" className="career-text-link">Mở PDF trong tab mới</a>}
                  </div>}
                  {cvPreview && <CvPdfPreview blob={cvPreview.blob} label={`Bản xem trước PDF của ${cv.name}`}
                    className="apply-cv-preview" errorMessage="Không hiển thị được bản xem trước. Hãy mở PDF trong tab mới." />}
                </div>;
              })}
            </fieldset>
            <Link href={systemCvsHref} onNavigate={onVisitSystemCvs} className="career-text-link">Quản lý CV hệ thống</Link>
          </>}
      </TabsContent>
      <TabsContent ref={savedPanel} value="saved">
        {savedLoading ? <p role="status">Đang tải thư viện CV…</p> : savedError ? <div role="alert"><p>{savedError}</p><Button type="button" variant="outline" onClick={() => void reload("saved")} disabled={blocked}>Tải lại thư viện</Button></div>
          : !saved.length ? empty("Bạn chưa tải lên CV nào.", true) : <fieldset className="apply-cv-options"><legend className="sr-only">Chọn CV đã tải</legend>{saved.map(cv => <div className="apply-saved-cv" key={cv.id}>
            <label className="apply-cv-option"><input type="radio" name="application-cv" value={cv.id} checked={value === cv.id} onChange={() => onChange(cv.id)} disabled={blocked} aria-label={cv.name} />
              <span><strong>{cv.name}</strong><small>{size(cv.sizeBytes)} · Tải ngày {date(cv.createdAt)}</small></span><FileText aria-hidden="true" />
            </label>
            <div className="apply-cv-actions"><button type="button" disabled={blocked} aria-label={`Xem ${cv.name}`} onClick={() => void mutate("preview", cv.id)}><Eye aria-hidden="true" />Xem CV</button>
              <button type="button" disabled={blocked} aria-label={`Xoá ${cv.name}`} onClick={() => setConfirmDelete(cv.id)}><Trash2 aria-hidden="true" />Xoá</button></div>
            {preview?.id === cv.id && <a href={preview.url} target="_blank" rel="noopener noreferrer" className="career-text-link">Mở bản xem trước</a>}
            {confirmDelete === cv.id && <div className="apply-delete-confirm"><p>Xoá CV khỏi thư viện? Bản CV trong các đơn đã nộp vẫn được giữ nguyên.</p><div className="apply-cv-actions"><button type="button" disabled={blocked} onClick={() => void mutate("delete", cv.id)}>Xác nhận xoá CV</button><button type="button" disabled={blocked} onClick={() => setConfirmDelete("")}>Giữ lại</button></div></div>}
          </div>)}</fieldset>}
      </TabsContent>
      <TabsContent value="upload">
        <div className="apply-cv-dropzone" onDragOver={event => event.preventDefault()} onDrop={event => { event.preventDefault(); chooseFiles(Array.from(event.dataTransfer.files)); }}>
          <Upload aria-hidden="true" /><strong>Kéo thả CV vào đây</strong><p>PDF · Tối đa 5MB</p>
          <Button type="button" variant="outline" disabled={blocked || uncertain} onClick={() => input.current?.click()}>{file ? "Đổi tệp" : "Chọn tệp"}</Button>
          <input ref={input} type="file" accept="application/pdf,.pdf" aria-label="Chọn tệp CV" className="sr-only" disabled={blocked || uncertain} onChange={event => { if (event.target.files?.length) chooseFiles(Array.from(event.target.files)); event.target.value = ""; }} />
        </div>
        {file && <div className="apply-pending-file"><FileText aria-hidden="true" /><span><strong>{file.name}</strong><small>{size(file.size)}</small></span><button type="button" disabled={blocked || uncertain} aria-label="Xoá tệp đã chọn" onClick={() => { setFile(null); setError(""); }}><Trash2 aria-hidden="true" /></button></div>}
        <p className="career-field-help">CV được lưu vào tài khoản để dùng cho những lần ứng tuyển sau.</p>
        <Button type="button" className="career-primary apply-upload-save" disabled={blocked || !file || uncertain} onClick={() => void mutate("upload")}>{busy ? "Đang xử lý…" : "Tải lên và lưu"}</Button>
      </TabsContent>
    </Tabs>
    {busy && <p role="status">Đang xử lý CV…</p>}
    {error && <p role="alert" className="career-dialog-error">{error}</p>}
    {uncertain && <div className="apply-upload-uncertain"><p>Chưa xác định được kết quả tải lên. Kiểm tra thư viện trước khi lưu lại để tránh trùng CV.</p><Button type="button" variant="outline" disabled={blocked || savedLoading} onClick={() => void reload("saved")}>Kiểm tra CV đã lưu</Button>{savedError && <p role="alert">{savedError}</p>}</div>}
  </section>;
}
