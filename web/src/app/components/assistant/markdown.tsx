import Markdown, { type Components } from "react-markdown";
import "@/app/components/rich-text/rich-text.css";

const Heading: Components["h1"] = ({ children }) => <p><strong>{children}</strong></p>;

/** Tiêu đề hiện như chữ đậm để không chen vào cấu trúc tiêu đề của trang. */
const COMPONENTS: Components = {
  h1: Heading, h2: Heading, h3: Heading, h4: Heading, h5: Heading, h6: Heading,
  a: ({ href, children }) => <a href={href} target="_blank" rel="noopener noreferrer">{children}</a>,
  pre: ({ children }) => <pre className="mb-2 overflow-x-auto rounded-lg bg-slate-100 p-3 text-xs">{children}</pre>,
};

/**
 * Câu trả lời của AI. react-markdown không chạy HTML thô; chặn thêm ảnh vì ảnh tự tải từ địa chỉ do mô hình viết ra
 * có thể làm lộ nội dung trò chuyện.
 */
export function ChatMarkdown({ children }: { children: string }) {
  return <div className="rich-text-content [overflow-wrap:anywhere]">
    <Markdown disallowedElements={["img"]} components={COMPONENTS}>{children}</Markdown>
  </div>;
}
