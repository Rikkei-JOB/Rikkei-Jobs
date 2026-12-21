"use client";

import { Download } from "lucide-react";
import { useRef, useState } from "react";
import { Button } from "@/app/components/ui/button";
import type { UpskillingFilters } from "@/interface/upskilling";
import { getErrorMessage } from "@/services/api";
import { upskillingService } from "@/services/upskilling.service";

/** Nút "Xuất Excel": tải file theo đúng bộ lọc đang áp (không gửi page). */
export function UpskillingExportButton({ filters }: { filters: UpskillingFilters }) {
  const [exporting, setExporting] = useState(false);
  const [message, setMessage] = useState<{ kind: "ok" | "error"; text: string } | null>(null);
  // Chặn bấm đúp đồng bộ: state chưa kịp cập nhật giữa hai lần bấm liên tiếp.
  const busy = useRef(false);

  async function handleExport() {
    if (busy.current) return;
    busy.current = true;
    setExporting(true);
    setMessage(null);
    try {
      const { rows } = await upskillingService.download(filters);
      setMessage({ kind: "ok", text: rows !== null ? `Đã xuất ${rows.toLocaleString("vi-VN")} ứng viên` : "Đã xuất file" });
    } catch (error) {
      setMessage({ kind: "error", text: getErrorMessage(error, "Không xuất được file, vui lòng thử lại") });
    } finally {
      busy.current = false;
      setExporting(false);
    }
  }

  return (
    <div className="flex flex-col items-start gap-1 sm:items-end">
      <Button type="button" variant="outline" onClick={() => void handleExport()} disabled={exporting}>
        <Download aria-hidden="true" /> {exporting ? "Đang xuất…" : "Xuất Excel"}
      </Button>
      {message?.kind === "error" && (
        <p role="alert" className="text-sm text-destructive">
          {message.text}
        </p>
      )}
      {message?.kind === "ok" && (
        <p role="status" className="text-sm text-muted-foreground">
          {message.text}
        </p>
      )}
    </div>
  );
}
