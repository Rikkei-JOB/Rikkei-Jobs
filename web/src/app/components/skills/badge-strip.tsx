"use client";

import * as React from "react";
import { Award, GraduationCap, type LucideIcon } from "lucide-react";
import { Button } from "@/app/components/ui/button";
import { META, SECONDARY_CTA } from "@/app/components/profile/display";
import { FormDialog } from "@/app/components/profile/form-dialog";
import { useBadges } from "@/hooks/use-skill-profile";

/** Dữ liệu hiển thị một huy hiệu (tương thích cả SkillBadge và PublicBadge). */
export type BadgeItem = {
  code: string;
  name: string;
  icon: string | null;
  condition: string;
  grantedAt: string;
};

const SECTION_LABEL = "Huy hiệu đã xác thực";

/** Ánh xạ mã biểu tượng từ backend sang component Lucide tương ứng. */
const BADGE_ICONS: Record<string, LucideIcon> = {
  award: Award,
  "graduation-cap": GraduationCap,
};

/** Định dạng ngày đạt huy hiệu sang dd/MM/yyyy theo múi giờ Việt Nam; giữ nguyên nếu ngày không hợp lệ. */
function formatGrantedDate(value: string): string {
  if (!value) return "—";
  try {
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return value;
    return date.toLocaleDateString("vi-VN", {
      timeZone: "Asia/Ho_Chi_Minh",
      day: "2-digit",
      month: "2-digit",
      year: "numeric",
    });
  } catch {
    return value;
  }
}

/** Dải huy hiệu dùng chung cho hồ sơ năng lực và trang hồ sơ công khai; bấm huy hiệu mở hộp thoại điều kiện đạt. */
export function BadgeStrip({
  badges,
  empty = "Chưa có huy hiệu nào",
}: {
  badges: BadgeItem[];
  empty?: string;
}) {
  const [selected, setSelected] = React.useState<BadgeItem | null>(null);
  const items = Array.isArray(badges) ? badges : [];

  return (
    <section aria-label={SECTION_LABEL} className="min-w-0 space-y-2.5">
      <h3 className="text-base font-semibold text-heading">{SECTION_LABEL}</h3>

      {items.length === 0 ? (
        <p className={META}>{empty}</p>
      ) : (
        <ul className="flex flex-wrap gap-2">
          {items.map((badge) => {
            const Icon =
              (badge.icon ? BADGE_ICONS[badge.icon.trim().toLowerCase()] : undefined) ?? Award;
            return (
              <li key={badge.code} className="max-w-full min-w-0">
                <button
                  type="button"
                  aria-haspopup="dialog"
                  onClick={() => setSelected(badge)}
                  className="inline-flex min-h-11 max-w-full cursor-pointer items-center gap-2 rounded-full border border-[#FECDD3] bg-[#FFF1F2] px-3.5 py-2 text-left text-sm font-medium text-[#941C25] transition-colors duration-150 hover:border-[#B4232D] focus-visible:ring-2 focus-visible:ring-[#B4232D] focus-visible:ring-offset-2 focus-visible:outline-none"
                >
                  <Icon className="size-4 shrink-0" aria-hidden="true" />
                  <span className="min-w-0 break-words">{badge.name}</span>
                </button>
              </li>
            );
          })}
        </ul>
      )}

      {selected ? (
        <FormDialog title={selected.name} onClose={() => setSelected(null)}>
          <div className="min-w-0 space-y-4">
            <dl className="min-w-0 space-y-3 text-sm">
              <div className="min-w-0 space-y-1">
                <dt className="font-semibold text-heading">Điều kiện đạt</dt>
                <dd className="break-words text-[#334155]">{selected.condition || "—"}</dd>
              </div>
              <div className="min-w-0 space-y-1">
                <dt className="font-semibold text-heading">Đạt từ</dt>
                <dd className="break-words text-[#334155]">
                  {formatGrantedDate(selected.grantedAt)}
                </dd>
              </div>
            </dl>
            <div className="flex justify-end">
              <Button
                type="button"
                variant="outline"
                className={SECONDARY_CTA}
                onClick={() => setSelected(null)}
              >
                Đóng
              </Button>
            </div>
          </div>
        </FormDialog>
      ) : null}
    </section>
  );
}

/** Khối huy hiệu tự nạp dữ liệu qua hook cho trang hồ sơ; ẩn khi gặp lỗi hoặc không có quyền xem (404). */
export function BadgeSection({ userId }: { userId?: string }) {
  const { data, isLoading, isError } = useBadges(userId);

  if (isLoading) {
    return (
      <section
        aria-label={SECTION_LABEL}
        aria-busy="true"
        className="animate-pulse space-y-2 rounded-xl border border-[#E2E8F0] bg-[#F6F7FA] p-3"
      >
        <div className="h-4 w-36 rounded bg-slate-200" />
        <div className="flex flex-wrap gap-2">
          <div className="h-11 w-36 rounded-full bg-slate-200" />
          <div className="h-11 w-32 rounded-full bg-slate-200" />
        </div>
      </section>
    );
  }

  if (isError) {
    return null;
  }

  return <BadgeStrip badges={data ?? []} />;
}
