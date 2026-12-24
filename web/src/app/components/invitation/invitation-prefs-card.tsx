"use client";

import Link from "next/link";
import { useInvitationPrefs } from "@/hooks/use-invitations";
import { useNow } from "@/hooks/use-now";

const LEVEL_LABEL: Record<string, string> = {
  INTERN: "Thực tập",
  FRESHER: "Fresher",
  JUNIOR: "Junior",
  MIDDLE: "Middle",
  SENIOR: "Senior",
};

function formatDate(value: string) {
  return value.slice(0, 10).split("-").reverse().join("/");
}

/**
 * DN-03: lối vào tuỳ chọn nhận lời mời, đặt ngay cạnh phần công khai hồ sơ của HS-05.
 *
 * Một ứng viên đang bị làm phiền sẽ quay về đúng chỗ họ đã bật công khai, nên các mức "nói không"
 * phải nhìn thấy được từ đây chứ không nằm ở một trang mà chỉ trang lời mời mới dẫn tới.
 */
export function InvitationPrefsCard() {
  const prefs = useInvitationPrefs();
  // Date.now() khi render là không thuần; useNow giữ mốc thời gian trong state.
  const now = useNow();

  const pausedUntil = prefs.data?.pausedUntil ?? null;
  const paused = pausedUntil !== null && new Date(pausedUntil).getTime() > now;
  const levels = prefs.data?.levels ?? [];
  const blocked = prefs.data?.blockedCompanies ?? [];

  return (
    <section
      aria-labelledby="invitation-prefs-title"
      data-testid="invitation-prefs-card"
      className="rounded-2xl border bg-background p-5"
    >
      <h2 id="invitation-prefs-title" className="text-lg font-semibold">
        Lời mời từ doanh nghiệp
      </h2>
      <p className="mt-1 text-xs/relaxed text-muted-foreground">
        Hồ sơ công khai là lời mời xem, không phải lời mời được làm phiền. Bạn có thể từ chối từng lời mời,
        chặn một công ty, tạm nghỉ, hoặc chỉ nhận lời mời cho vài cấp độ.
      </p>

      <ul className="mt-3 space-y-1 text-sm">
        <li>
          Tạm nghỉ:{" "}
          <strong>{paused ? `đến ${formatDate(pausedUntil!)}` : "không"}</strong>
        </li>
        <li>
          Cấp độ nhận lời mời:{" "}
          <strong>
            {levels.length === 0 ? "tất cả" : levels.map((level) => LEVEL_LABEL[level] ?? level).join(", ")}
          </strong>
        </li>
        <li>
          Công ty đã chặn: <strong>{blocked.length}</strong>
        </li>
      </ul>

      <div className="mt-4 flex flex-wrap gap-3 text-sm">
        <Link href="/candidate/invitation-prefs" className="font-semibold text-primary hover:underline">
          Chỉnh tuỳ chọn nhận lời mời
        </Link>
        <Link href="/candidate/invitations" className="text-primary hover:underline">
          Xem lời mời của tôi
        </Link>
      </div>
    </section>
  );
}
