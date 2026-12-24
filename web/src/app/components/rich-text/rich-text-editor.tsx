"use client";

import dynamic from "next/dynamic";
import type { RichTextEditorProps } from "./ckeditor-field";

/** Khung chờ cùng chiều cao tối thiểu trong lúc CKEditor đang được nạp ở trình duyệt. */
function EditorPlaceholder({ minHeight = 160 }: { minHeight?: number }) {
  return (
    <div
      aria-busy="true"
      className="w-full animate-pulse rounded-lg border border-input bg-muted/40"
      style={{ minHeight: minHeight + 42 }}
    />
  );
}

/** CKEditor chỉ chạy ở trình duyệt nên nạp động và tắt SSR. */
const CkeditorField = dynamic(() => import("./ckeditor-field"), {
  ssr: false,
  loading: () => <EditorPlaceholder />,
});

/** Ô soạn thảo văn bản có định dạng (CKEditor 5), dùng được với react-hook-form `Controller`. */
export function RichTextEditor(props: RichTextEditorProps) {
  return <CkeditorField {...props} />;
}

export type { RichTextEditorProps };
