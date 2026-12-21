/** Vẽ từng trang theo chiều rộng khung xem trước và mật độ điểm ảnh của thiết bị. */
export async function renderCvPdf(blob: Blob, width: number, cancelled: () => boolean) {
  const pdfjs = await import("pdfjs-dist");
  const data = new Uint8Array(await blob.arrayBuffer());
  if (cancelled()) return null;

  const port = new Worker(new URL("pdfjs-dist/build/pdf.worker.min.mjs", import.meta.url), { type: "module" });
  const worker = pdfjs.PDFWorker.create({ port });
  const task = pdfjs.getDocument({ data, worker });
  try {
    const doc = await task.promise;
    const canvases: HTMLCanvasElement[] = [];
    for (let n = 1; n <= doc.numPages; n++) {
      if (cancelled()) return null;
      const page = await doc.getPage(n);
      const viewport = page.getViewport({ scale: width / page.getViewport({ scale: 1 }).width * window.devicePixelRatio });
      const canvas = document.createElement("canvas");
      canvas.width = Math.floor(viewport.width);
      canvas.height = Math.floor(viewport.height);
      canvas.className = "block h-auto w-full bg-white";
      await page.render({ canvas, viewport }).promise;
      canvases.push(canvas);
    }
    return canvases;
  } finally {
    try {
      await task.destroy();
    } finally {
      worker.destroy();
      port.terminate();
    }
  }
}
