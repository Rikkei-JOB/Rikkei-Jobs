"use client";

import { ListError, ListLoading } from "@/app/components/ui/list-feedback";
import Link from "next/link";
import * as React from "react";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import {
  useInvitationPrefs,
  useSaveInvitationPrefs,
  useUnblockCompany,
} from "@/hooks/use-invitations";
import { JOB_LEVELS } from "@/interface/invitation";
import { getErrorMessage } from "@/services/api";

const PAUSE_OPTIONS = [14, 30, 90];

const LEVEL_LABEL: Record<string, string> = {
  INTERN: "Thực tập",
  FRESHER: "Fresher",
  JUNIOR: "Junior",
  MIDDLE: "Middle",
  SENIOR: "Senior",
};

function daysFromNow(days: number) {
  return new Date(Date.now() + days * 86_400_000).toISOString();
}

/**
 * DN-03: bốn mức nói "không" của ứng viên.
 *
 * Mức mặc định (trần lời mời đang chờ) không có nút nào ở đây — nó bảo vệ ứng viên kể cả khi họ không
 * biết trang này tồn tại. Tạm nghỉ tối đa 90 ngày, để nó không thành nút tắt hẳn trá hình.
 */
export default function InvitationPrefsPage() {
  const prefs = useInvitationPrefs();
  const save = useSaveInvitationPrefs();
  const unblock = useUnblockCompany();

  // Không sao chép dữ liệu server vào state bằng effect: chỉ giữ bản nháp khi người dùng đã sửa,
  // còn lại đọc thẳng từ query. Nhờ vậy dữ liệu mới tải về không bị bản nháp rỗng đè lên.
  const [draft, setDraft] = React.useState<{ pausedUntil: string | null; levels: string[] } | null>(null);
  const [saved, setSaved] = React.useState(false);
  const [error, setError] = React.useState<string | null>(null);

  const pausedUntil = draft ? draft.pausedUntil : (prefs.data?.pausedUntil ?? null);
  const levels = draft ? draft.levels : (prefs.data?.levels ?? []);
  const edit = (change: Partial<{ pausedUntil: string | null; levels: string[] }>) =>
    setDraft({ pausedUntil, levels, ...change });

  async function onSave() {
    setError(null);
    setSaved(false);
    try {
      await save.mutateAsync({ pausedUntil, levels });
      setSaved(true);
    } catch (cause) {
      setError(getErrorMessage(cause));
    }
  }

  if (prefs.isPending) return <ListLoading />;
  if (prefs.isError && !prefs.data) {
    return <ListError error={prefs.error} pending={prefs.isFetching} retry={() => void prefs.refetch()} />;
  }

  return (
    <div className="mx-auto w-full max-w-3xl px-4 py-6">
      <h1 className="text-xl font-bold">Tuỳ chọn nhận lời mời</h1>
      <p className="mt-1 text-xs text-muted-foreground">
        Hồ sơ công khai là lời mời xem, không phải lời mời được làm phiền.{" "}
        <Link href="/candidate/invitations" className="text-primary hover:underline">
          Xem lời mời của bạn
        </Link>
      </p>

      {error ? (
        <Alert variant="destructive" className="mt-4">
          {error}
        </Alert>
      ) : null}
      {saved ? <Alert className="mt-4">Đã lưu</Alert> : null}

      <section className="mt-5 rounded-xl border bg-background p-4">
        <h2 className="font-semibold">Tạm nghỉ nhận lời mời</h2>
        <p className="mt-1 text-xs text-muted-foreground">
          Tự hết hạn, tối đa 90 ngày. Muốn dừng hẳn thì gỡ hồ sơ khỏi chế độ công khai.
        </p>
        <div className="mt-3 flex flex-wrap gap-2">
          <Button
            type="button"
            variant={pausedUntil ? "outline" : "default"}
            size="sm"
            data-testid="pause-off"
            onClick={() => edit({ pausedUntil: null })}
          >
            Không
          </Button>
          {PAUSE_OPTIONS.map((days) => (
            <Button
              key={days}
              type="button"
              variant="outline"
              size="sm"
              data-testid={`pause-${days}`}
              onClick={() => edit({ pausedUntil: daysFromNow(days) })}
            >
              {days} ngày
            </Button>
          ))}
        </div>
        {pausedUntil ? (
          <p className="mt-2 text-xs text-muted-foreground">
            Đang tạm nghỉ đến {pausedUntil.slice(0, 10).split("-").reverse().join("/")}
          </p>
        ) : null}
      </section>

      <section className="mt-4 rounded-xl border bg-background p-4">
        <h2 className="font-semibold">Chỉ nhận lời mời cho cấp độ</h2>
        <p className="mt-1 text-xs text-muted-foreground">Không chọn gì nghĩa là nhận tất cả.</p>
        <div className="mt-3 flex flex-wrap gap-3">
          {JOB_LEVELS.map((level) => (
            <label key={level} className="flex items-center gap-2 text-sm">
              <input
                type="checkbox"
                data-testid={`level-${level}`}
                checked={levels.includes(level)}
                onChange={(event) =>
                  edit({
                    levels: event.target.checked
                      ? [...levels, level]
                      : levels.filter((item) => item !== level),
                  })
                }
              />
              {LEVEL_LABEL[level]}
            </label>
          ))}
        </div>
      </section>

      <div className="mt-4 flex justify-end">
        <Button type="button" data-testid="prefs-save" disabled={save.isPending} onClick={() => void onSave()}>
          {save.isPending ? "Đang lưu..." : "Lưu thay đổi"}
        </Button>
      </div>

      <section className="mt-4 rounded-xl border bg-background p-4">
        <h2 className="font-semibold">Công ty đã chặn</h2>
        {unblock.isError && <Alert variant="destructive">{getErrorMessage(unblock.error)}</Alert>}
        {unblock.isSuccess && <p role="status">Đã bỏ chặn công ty.</p>}
        {(prefs.data?.blockedCompanies ?? []).length === 0 ? (
          <div className="mt-2 space-y-2 text-sm">
            <p>Bạn chưa chặn công ty nào.</p>
            <Link className="font-semibold text-primary underline" href="/candidate/invitations">Quản lý lời mời</Link>
          </div>
        ) : (
          <ul className="mt-3 space-y-2">
            {(prefs.data?.blockedCompanies ?? []).map((company) => (
              <li key={company.companyId} className="flex items-center justify-between gap-3 text-sm">
                <span className="break-words">{company.companyName}</span>
                <Button
                  type="button"
                  variant="outline"
                  size="sm"
                  data-testid={`unblock-${company.companyId}`}
                  disabled={unblock.isPending}
                  onClick={() => unblock.mutate(company.companyId)}
                >
                  Bỏ chặn
                </Button>
              </li>
            ))}
          </ul>
        )}
      </section>
    </div>
  );
}
