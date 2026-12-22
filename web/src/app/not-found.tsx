import type { Metadata } from "next";
import { StatusLink, StatusPage } from "@/app/components/system/status-page";

export const metadata: Metadata = { title: "Không tìm thấy trang · Rikkei Jobs" };

/** NT-09: mọi đường dẫn không tồn tại (và notFound() trong trang) hiện trang này với mã 404. */
export default function NotFound() {
  return (
    <StatusPage
      code="404"
      title="Không tìm thấy trang"
      description={
        <p>
          Đường dẫn có thể đã gõ sai, hoặc trang đã được chuyển đi. Bạn có thể về trang chủ hoặc tìm việc làm đang tuyển.
        </p>
      }
      actions={
        <>
          <StatusLink href="/" primary>
            Về trang chủ
          </StatusLink>
          <StatusLink href="/jobs">Tìm việc làm</StatusLink>
        </>
      }
    />
  );
}
