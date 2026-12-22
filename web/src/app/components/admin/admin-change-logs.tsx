"use client";

import { useState } from "react";
import { ChevronLeft, ChevronRight, History, Inbox, RotateCcw } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { TaskBanner } from "@/app/components/ui/task-banner";
import { useChangeLogs } from "@/hooks/use-admin";
import type { ChangeEntity, ChangeLog } from "@/interface/admin";
import { ENTITY_LABEL, errorText, fieldError, formatDateTime } from "./admin-format";
import "./admin.css";

const PAGE_SIZE = 20;
const ENTITY_OPTIONS = [{ value: "", label: "Mọi loại dữ liệu" },
  ...(Object.keys(ENTITY_LABEL) as ChangeEntity[]).map(value => ({ value, label: ENTITY_LABEL[value] }))];

/** Lịch sử thay đổi (NT-12): mọi lần ADMIN sửa dữ liệu, giá trị cũ/mới và lý do. Chỉ thêm, không sửa hay xoá được. */
export function AdminChangeLogs() {
  const [filter, setFilter] = useState<{ entity: ChangeEntity | ""; from: string; to: string }>({ entity: "", from: "", to: "" });
  const [page, setPage] = useState(1);
  const logs = useChangeLogs({ entity: filter.entity || undefined, from: filter.from, to: filter.to, page, size: PAGE_SIZE });
  const pages = logs.data ? Math.max(1, Math.ceil(logs.data.total / PAGE_SIZE)) : 1;
  const filtered = Boolean(filter.entity || filter.from || filter.to);
  const change = (patch: Partial<typeof filter>) => { setFilter(prev => ({ ...prev, ...patch })); setPage(1); };
  const dateError = fieldError(logs.error, "from");

  return <div className="adm">
    <TaskBanner eyebrow="Dữ liệu" title="Lịch sử thay đổi" illustration="dashboard" compact
      description="Mỗi lần quản trị viên sửa kỹ năng, trọng số, mẫu phiếu, hồ sơ hay bằng chứng đều ghi lại giá trị cũ, mới và lý do. Ngày tính theo giờ Việt Nam." />

    <div className="adm-filters">
      <div className="adm-label"><span>Loại dữ liệu</span>
        <SelectMenu value={filter.entity} onValueChange={value => change({ entity: value as ChangeEntity | "" })} options={ENTITY_OPTIONS}
          aria-label="Loại dữ liệu" active={filter.entity !== ""} /></div>
      <label className="adm-label" htmlFor="log-from">Từ ngày<input id="log-from" className="adm-input" type="date" value={filter.from} max={filter.to || undefined}
        onChange={event => change({ from: event.target.value })} /></label>
      <label className="adm-label" htmlFor="log-to">Đến ngày<input id="log-to" className="adm-input" type="date" value={filter.to} min={filter.from || undefined}
        onChange={event => change({ to: event.target.value })} /></label>
      {filtered && <button type="button" className="adm-btn" onClick={() => change({ entity: "", from: "", to: "" })}><RotateCcw aria-hidden="true" />Xoá lọc</button>}
      {logs.data && <span className="adm-muted pb-2">{logs.data.total} dòng</span>}
    </div>

    {logs.error ? <div role="alert" className="adm-panel adm-panel-body"><p>{dateError ?? errorText(logs.error)}</p>
      {!dateError && <Button variant="outline" className="mt-3" onClick={() => logs.refetch()}>Thử lại</Button>}</div>
      : logs.isPending ? <div className="h-64 rounded-xl bg-[var(--surface-border)] motion-safe:animate-pulse" role="status" aria-label="Đang tải" />
      : logs.data.items.length === 0 ? <p className="adm-empty flex-wrap adm-panel px-5"><Inbox aria-hidden="true" />{filtered ? "Không có thay đổi khớp bộ lọc." : "Chưa có thay đổi nào."}{" "}
          <Button variant="link" onClick={() => void logs.refetch()}>Làm mới</Button>
        </p>
      : <>
        <div className="adm-table-wrap" data-cards aria-busy={logs.isFetching}>
          <table className="adm-table">
            <thead><tr><th>Thời điểm</th><th>Dữ liệu</th><th>Trường</th><th>Thay đổi</th><th>Lý do</th></tr></thead>
            <tbody>{logs.data.items.map(log => <tr key={log.id}>
              <td className="whitespace-nowrap">{formatDateTime(log.createdAt)}</td>
              <td><span className="adm-badge" data-tone="muted">{ENTITY_LABEL[log.entity]}</span>
                <small className="mt-1 block max-w-40 truncate font-mono text-xs text-[var(--text-muted)]" title={log.entityId}>{log.entityId}</small></td>
              <td><span className="adm-code">{log.field}</span></td>
              <td className="max-w-md"><Diff log={log} /></td>
              <td className="max-w-56">{log.reason ?? <span className="adm-muted">—</span>}</td>
            </tr>)}</tbody>
          </table>
        </div>
        <ul className="adm-cards">{logs.data.items.map(log => <li key={log.id} className="adm-card">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="adm-badge" data-tone="muted">{ENTITY_LABEL[log.entity]}</span>
            <span className="adm-muted">{formatDateTime(log.createdAt)}</span>
          </div>
          <p className="text-sm"><span className="adm-code">{log.field}</span></p>
          <Diff log={log} />
          {log.reason && <p className="text-sm"><span className="adm-muted">Lý do: </span>{log.reason}</p>}
        </li>)}</ul>
      </>}

    {pages > 1 && <div className="adm-pager">
      <span className="inline-flex items-center gap-1.5"><History className="size-4" aria-hidden="true" />Trang {page}/{pages}</span>
      <div className="flex gap-2">
        <button type="button" className="adm-btn" disabled={page <= 1} onClick={() => setPage(page - 1)}><ChevronLeft aria-hidden="true" />Trước</button>
        <button type="button" className="adm-btn" disabled={page >= pages} onClick={() => setPage(page + 1)}>Sau<ChevronRight aria-hidden="true" /></button>
      </div>
    </div>}
  </div>;
}

function Diff({ log }: { log: ChangeLog }) {
  return <div className="grid gap-0.5 text-sm">
    {log.oldValue !== null && <span className="adm-diff-old"><span className="sr-only">Giá trị cũ: </span>{log.oldValue}</span>}
    {log.newValue !== null ? <span className="adm-diff-new"><span className="sr-only">Giá trị mới: </span>{log.newValue}</span>
      : <span className="adm-muted">(đã xoá)</span>}
  </div>;
}
