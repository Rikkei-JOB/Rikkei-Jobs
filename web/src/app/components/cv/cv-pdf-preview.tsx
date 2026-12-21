"use client";

import { useEffect, useRef, useState } from "react";
import { renderCvPdf } from "@/lib/render-cv-pdf";

export function CvPdfPreview({ blob, label, className, errorMessage }: {
  blob: Blob; label: string; className?: string; errorMessage: string;
}) {
  const box = useRef<HTMLDivElement>(null);
  const [status, setStatus] = useState<"loading" | "ready" | "error">("loading");

  useEffect(() => {
    const container = box.current;
    if (!container) return;
    let cancelled = false;
    renderCvPdf(blob, container.clientWidth || 600, () => cancelled).then(pages => {
      if (cancelled || !pages) return;
      container.replaceChildren(...pages);
      setStatus("ready");
    }).catch(() => {
      if (!cancelled) setStatus("error");
    });
    return () => { cancelled = true; };
  }, [blob]);

  return <>
    {status === "loading" && <p role="status">Đang dựng bản xem trước…</p>}
    {status === "error" && <p role="alert">{errorMessage}</p>}
    <div ref={box} role="img" aria-label={label} className={className} />
  </>;
}
