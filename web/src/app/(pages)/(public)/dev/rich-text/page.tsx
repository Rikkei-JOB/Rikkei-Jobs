import { notFound } from "next/navigation";
import { RichTextPlayground } from "./rich-text-playground";

/** Trang thử chỉ dùng khi phát triển hoặc chạy Playwright; bản production thật thì ẩn. */
export default function RichTextDevPage() {
  if (process.env.NODE_ENV === "production" && process.env.PLAYWRIGHT_TEST !== "1") {
    notFound();
  }
  return <RichTextPlayground />;
}
