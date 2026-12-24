"use client";

import * as React from "react";
import { CKEditor } from "@ckeditor/ckeditor5-react";
import DOMPurify from "dompurify";
import {
  Bold,
  ClassicEditor,
  Essentials,
  Italic,
  Link,
  List,
  Paragraph,
  Undo,
  type EditorConfig,
} from "ckeditor5";
import translations from "ckeditor5/translations/vi.js";
import "ckeditor5/ckeditor5.css";
import "./rich-text.css";
import { isRichEmpty, plainTextLength, toEditorHtml } from "@/lib/rich-text";
import { cn } from "cn";

export interface RichTextEditorProps {
  value: string;
  onChange: (html: string) => void;
  onBlur?: () => void;
  id?: string;
  /** Tên truy cập của vùng soạn. */
  label: string;
  placeholder?: string;
  disabled?: boolean;
  invalid?: boolean;
  /** Giới hạn độ dài văn bản thuần; chỉ hiển thị bộ đếm, không chặn gõ. */
  maxLength?: number;
  minHeight?: number;
}

/** Thân CKEditor; chỉ được nạp qua `rich-text-editor.tsx` (ssr: false). */
export default function CkeditorField({
  value,
  onChange,
  onBlur,
  id,
  label,
  placeholder,
  disabled = false,
  invalid = false,
  maxLength,
  minHeight = 160,
}: RichTextEditorProps) {
  const editorRef = React.useRef<ClassicEditor | null>(null);
  // Bật khi nạp/setData từ ngoài để không báo onChange (không làm form "dirty").
  const silentRef = React.useRef(false);
  const onChangeRef = React.useRef(onChange);
  const onBlurRef = React.useRef(onBlur);
  React.useEffect(() => {
    onChangeRef.current = onChange;
    onBlurRef.current = onBlur;
  });

  // Dữ liệu ban đầu chỉ lấy một lần; các lần đổi sau đi qua setData.
  const [initialData] = React.useState(() => toEditorHtml(value));

  const config = React.useMemo<EditorConfig>(
    () => ({
      licenseKey: "GPL",
      plugins: [Essentials, Paragraph, Bold, Italic, List, Link, Undo],
      toolbar: ["undo", "redo", "|", "bold", "italic", "|", "bulletedList", "numberedList", "|", "link"],
      language: "vi",
      translations: [translations],
      label,
      placeholder,
      link: {
        addTargetToExternalLinks: false,
        allowedProtocols: ["http", "https", "mailto"],
      },
    }),
    // Cấu hình chỉ áp dụng lúc khởi tạo editor.
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [],
  );

  // value đổi từ ngoài (reset form) và khác dữ liệu hiện tại thì nạp lại, không báo onChange.
  React.useEffect(() => {
    const editor = editorRef.current;
    if (!editor) return;
    const next = toEditorHtml(value);
    const current = editor.getData();
    if (next === current || (isRichEmpty(next) && isRichEmpty(current))) return;
    silentRef.current = true;
    try {
      editor.setData(next);
    } finally {
      silentRef.current = false;
    }
  }, [value]);

  const applyInvalid = React.useCallback(
    (editor: ClassicEditor, isInvalid: boolean) => {
      const root = editor.editing.view.document.getRoot();
      if (!root) return;
      editor.editing.view.change((writer) => {
        if (isInvalid) writer.setAttribute("aria-invalid", "true", root);
        else writer.removeAttribute("aria-invalid", root);
      });
    },
    [],
  );

  React.useEffect(() => {
    const editor = editorRef.current;
    if (editor) applyInvalid(editor, invalid);
  }, [invalid, applyInvalid]);

  const count = maxLength !== undefined ? plainTextLength(value) : 0;
  const over = maxLength !== undefined && count > maxLength;

  return (
    <div className="w-full">
      <div
        id={id}
        data-slot="rich-text-editor"
        data-invalid={invalid ? "true" : undefined}
        data-disabled={disabled ? "true" : undefined}
        className={cn("rich-text-editor", disabled && "rich-text-editor--disabled")}
        style={{ "--rich-text-min-height": `${minHeight}px` } as React.CSSProperties}
      >
        <CKEditor
          editor={ClassicEditor}
          config={config}
          data={initialData}
          disabled={disabled}
          onReady={(editor) => {
            editorRef.current = editor;
            // CKEditor mặc định xuất chữ nghiêng bằng <i>; ép thành <em> để khớp allowlist của sanitizer.
            editor.conversion.for("downcast").attributeToElement({
              model: "italic",
              view: "em",
              converterPriority: "high",
            });
            applyInvalid(editor, invalid);
            const next = toEditorHtml(value);
            if (next !== editor.getData()) {
              silentRef.current = true;
              try {
                editor.setData(next);
              } finally {
                silentRef.current = false;
              }
            }
          }}
          onChange={(_event, editor) => {
            if (silentRef.current) return;
            const data = editor.getData();
            // Lọc lại HTML dán từ ngoài (vd href javascript:); effect đồng bộ value sẽ nạp bản sạch vào editor.
            const clean = DOMPurify.sanitize(data, {
              ALLOWED_TAGS: ["p", "br", "strong", "em", "ul", "ol", "li", "a"],
              ALLOWED_ATTR: ["href", "rel"],
              ALLOWED_URI_REGEXP: /^(?:https?|mailto):/i,
            });
            onChangeRef.current(isRichEmpty(clean) ? "" : clean);
          }}
          onBlur={() => onBlurRef.current?.()}
          onAfterDestroy={() => {
            editorRef.current = null;
          }}
        />
      </div>
      {maxLength !== undefined && (
        <p
          aria-live="polite"
          className={cn(
            "mt-1 text-right text-xs",
            over ? "font-medium text-destructive" : "text-muted-foreground",
          )}
        >
          {count}/{maxLength}
        </p>
      )}
    </div>
  );
}
