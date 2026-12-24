import { Alert } from "@/app/components/ui/alert";

interface LockNoticeProps {
  nextAllowedAt: string;
}

/** Định dạng chuỗi thời gian ISO sang ngày giờ tiếng Việt; giữ nguyên nếu không hợp lệ. */
export function formatDateTime(iso: string): string {
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) {
    return iso;
  }
  return new Intl.DateTimeFormat("vi-VN", {
    dateStyle: "long",
    timeStyle: "short",
  }).format(date);
}

/** Thông báo khi ứng viên đang trong thời gian khoá 7 ngày giữa hai lần tự đánh giá. */
export function LockNotice({ nextAllowedAt }: LockNoticeProps) {
  return (
    <Alert variant="warning" data-testid="lock-notice" className="space-y-1">
      <p className="font-semibold">Bạn đã tự đánh giá gần đây</p>
      <p>
        Mỗi ứng viên chỉ gửi một lần trong 7 ngày. Bạn có thể gửi lại từ{" "}
        <b className="font-semibold">{formatDateTime(nextAllowedAt)}</b>.
      </p>
    </Alert>
  );
}
