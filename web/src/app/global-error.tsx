"use client";

import "./globals.css";
import { useEffect } from "react";

/**
 * NT-09: lỗi ở chính layout gốc. Trang này thay cả layout nên phải tự có html/body và không dùng component
 * phụ thuộc provider. Giữ tối giản để chắc chắn hiển thị được.
 */
export default function GlobalError({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  useEffect(() => {
    console.error(error);
  }, [error]);

  return (
    <html lang="vi">
      <body>
        <main className="flex min-h-dvh flex-col items-center justify-center bg-[#F6F7FA] px-4 text-center">
          <p className="text-6xl font-bold text-[#B4232D]" aria-hidden="true">
            Lỗi
          </p>
          <h1 className="mt-4 text-2xl font-bold text-[#18233A]">Rikkei Jobs đang gặp sự cố</h1>
          <p className="mt-3 max-w-md text-base text-[#334155]">
            Ứng dụng không tải được. Bạn hãy thử lại; nếu vẫn lỗi, vui lòng quay lại sau ít phút.
          </p>
          <div className="mt-8 flex flex-wrap justify-center gap-3">
            <button
              type="button"
              onClick={() => reset()}
              className="min-h-11 rounded-xl bg-[#B4232D] px-6 text-sm font-bold text-white hover:bg-[#941C25]"
            >
              Thử lại
            </button>
            {/* Tải lại cứng: layout gốc đã hỏng nên không dựa vào điều hướng phía client. */}
            {/* eslint-disable-next-line @next/next/no-html-link-for-pages */}
            <a href="/" className="inline-flex min-h-11 items-center rounded-xl border border-[#CBD5E1] bg-white px-6 text-sm font-bold text-[#051A53]">
              Về trang chủ
            </a>
          </div>
          {error.digest ? (
            <p className="mt-6 text-sm text-[#64748B]">
              Mã tham chiếu: <code className="font-mono">{error.digest}</code>
            </p>
          ) : null}
        </main>
      </body>
    </html>
  );
}
