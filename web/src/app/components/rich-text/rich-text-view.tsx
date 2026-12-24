"use client";

import DOMPurify from "dompurify";
import { createElement, useSyncExternalStore, type ReactNode } from "react";

import { isRichEmpty, isRichHtml, stripHtml } from "@/lib/rich-text";

import "./rich-text.css";

type RichTextTag = "div" | "span" | "section" | "article";

type RichTextViewProps = {
  value: string | null | undefined;
  className?: string;
  as?: RichTextTag;
};

const SANITIZE_CONFIG = {
  ALLOWED_TAGS: ["p", "br", "strong", "em", "ul", "ol", "li", "a"],
  ALLOWED_ATTR: ["href", "rel"],
  ALLOWED_URI_REGEXP: /^(?:https?|mailto):/i,
};

// Đăng ký hook đúng một lần ở mức module (DOMPurify chỉ dùng được khi có DOM).
let hookRegistered = false;
if (typeof window !== "undefined" && !hookRegistered) {
  hookRegistered = true;
  DOMPurify.addHook("afterSanitizeAttributes", (node) => {
    if (node.tagName === "A") {
      node.setAttribute("rel", "noopener noreferrer");
      node.setAttribute("target", "_blank");
    }
  });
}

const subscribeNoop = () => () => {};

const BULLET =/^[-•*]\s*/;

/** Văn bản thuần cũ: đoạn tách theo dòng trống, xuống dòng đơn giữ `<br>`, mọi dòng bắt đầu bằng -, •, * thì thành danh sách. */
function renderPlainText(text: string): ReactNode {
  const normalized = text.replace(/\r\n?/g, "\n").trim();
  const lines = normalized.split("\n").map((line) => line.trim()).filter(Boolean);
  if (lines.length > 0 && lines.every((line) => BULLET.test(line))) {
    return (
      <ul>
        {lines.map((line, index) => (
          <li key={index}>{line.replace(BULLET, "")}</li>
        ))}
      </ul>
    );
  }
  return normalized.split(/\n{2,}/).map((paragraph, index) => (
    <p key={index}>
      {paragraph.split("\n").map((line, lineIndex) => (
        <span key={lineIndex}>
          {lineIndex > 0 && <br />}
          {line}
        </span>
      ))}
    </p>
  ));
}

/** Hiển thị an toàn HTML mới (đã lọc bằng DOMPurify sau khi mount) và văn bản thuần cũ. */
export function RichTextView({ value, className, as = "div" }: RichTextViewProps) {
  // false ở server và lần hydrate đầu, true sau khi mount ở client.
  const mounted = useSyncExternalStore(subscribeNoop, () => true, () => false);

  if (!value || isRichEmpty(value)) return null;

  const classes = className ? `${className} rich-text-content` : "rich-text-content";

  if (!isRichHtml(value)) {
    return createElement(as, { className: classes }, renderPlainText(value));
  }

  if (!mounted) {
    // Server và lần hydrate đầu: chỉ văn bản, không bao giờ HTML chưa lọc.
    return createElement(as, { className: `${classes} whitespace-pre-line` }, stripHtml(value));
  }

  const html = DOMPurify.sanitize(value, SANITIZE_CONFIG);
  return createElement(as, { className: classes, dangerouslySetInnerHTML: { __html: html } });
}
