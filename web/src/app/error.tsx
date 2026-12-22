"use client";

import { useEffect } from "react";
import { Button } from "@/app/components/ui/button";
import { StatusLink, StatusPage } from "@/app/components/system/status-page";

/**
 * NT-09: trang lỗi chung khi một trang gặp lỗi không lường trước lúc hiển thị.
 * Không in chi tiết lỗi cho người dùng; chỉ hiện mã tham chiếu (digest) để đối chiếu log server.
 */
export default function ErrorPage({ error, reset }: { error: Error & { digest?: string }; reset: () => void }) {
  useEffect(() => {
    console.error(error);
  }, [error]);

  return (
    <StatusPage
      code="Lỗi"
      title="Đã có lỗi xảy ra"
      description={<p>Trang này gặp sự cố khi hiển thị. Bạn hãy thử lại; nếu vẫn lỗi, vui lòng quay lại sau ít phút.</p>}
      actions={
        <>
          <Button size="lg" onClick={() => reset()}>
            Thử lại
          </Button>
          <StatusLink href="/">Về trang chủ</StatusLink>
        </>
      }
      footnote={error.digest ? <>Mã tham chiếu: <code className="font-mono">{error.digest}</code></> : undefined}
    />
  );
}
