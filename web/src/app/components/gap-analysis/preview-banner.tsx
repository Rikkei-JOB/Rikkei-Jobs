import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";

interface PreviewBannerProps {
  jobName: string | null;
  busy: boolean;
  error: string | null;
  onSetTarget: () => void;
}

/** Dải thông báo khi ứng viên đang xem thử phân tích khoảng thiếu theo một JD cụ thể. */
export function PreviewBanner({ jobName, busy, error, onSetTarget }: PreviewBannerProps) {
  return (
    <div>
      <Alert variant="default" className="flex flex-wrap items-center justify-between gap-3">
        <div className="min-w-0 space-y-0.5">
          <p className="break-words font-semibold">
            Đang xem thử theo JD: {jobName ?? "JD này"}
          </p>
          <p className="text-xs">
            Đây chỉ là bản xem thử, mục tiêu đã lưu của bạn chưa thay đổi.
          </p>
        </div>
        <Button type="button" size="lg" onClick={onSetTarget} disabled={busy}>
          {busy ? "Đang lưu…" : "Đặt làm mục tiêu"}
        </Button>
      </Alert>
      {error !== null ? (
        <Alert variant="destructive" className="mt-2">
          {error}
        </Alert>
      ) : null}
    </div>
  );
}
