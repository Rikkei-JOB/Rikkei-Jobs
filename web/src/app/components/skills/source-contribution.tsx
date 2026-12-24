"use client";

import { Popover } from "@base-ui/react/popover";
import { Info } from "lucide-react";
import { BADGE, META, TONE } from "@/app/components/profile/display";
import type { ManualScore, SkillSource, SourceContribution } from "@/interface/skill";

/** Tên ngắn tiếng Việt cho từng nguồn điểm, đồng bộ với skill-profile.tsx. */
const SOURCE_SHORT: Record<SkillSource, string> = {
  LMS: "LMS",
  EXAM: "Khảo thí",
  INTERNSHIP: "Thực tập",
  MENTOR: "Mentor",
  SELF: "Tự khai",
};

const MAX_REASON_TITLE_LENGTH = 120;

/** Giới hạn tỷ lệ thanh ngang trong khoảng 0..100%. */
function clampPercent(value: number): number {
  return Math.min(100, Math.max(0, value));
}

/** Cắt chuỗi lý do cho thuộc tính title tối đa 120 ký tự. */
function truncateReason(reason: string): string {
  if (reason.length <= MAX_REASON_TITLE_LENGTH) return reason;
  return `${reason.slice(0, MAX_REASON_TITLE_LENGTH - 1)}…`;
}

/** Định dạng ngày chỉnh điểm sang dd/MM/yyyy theo múi giờ Việt Nam; giữ nguyên nếu không hợp lệ. */
function formatAdjustedDate(value: string): string {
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

/** Kiểm tra phần tử đóng góp nguồn hợp lệ để tránh hiện chữ undefined khi dữ liệu thiếu. */
function isValidSourceContribution(item: unknown): item is SourceContribution {
  if (!item || typeof item !== "object") return false;
  const candidate = item as Partial<SourceContribution>;
  return (
    typeof candidate.source === "string" &&
    candidate.source.trim().length > 0 &&
    typeof candidate.score === "number" &&
    Number.isFinite(candidate.score) &&
    typeof candidate.weight === "number" &&
    Number.isFinite(candidate.weight) &&
    typeof candidate.share === "number" &&
    Number.isFinite(candidate.share)
  );
}

/** Nhãn báo điểm kỹ năng đã được quản trị viên chỉnh tay kèm lý do. */
export function AdjustedBadge({ manual }: { manual?: ManualScore | null }) {
  if (!manual || typeof manual !== "object") {
    return null;
  }

  const reason = typeof manual.reason === "string" ? manual.reason.trim() : "";
  const title = reason ? truncateReason(reason) : undefined;
  const ariaLabel = reason
    ? `Điểm đã được admin điều chỉnh: ${reason}`
    : "Điểm đã được admin điều chỉnh";

  return (
    <span className={`${BADGE} ${TONE.warning}`} title={title} aria-label={ariaLabel}>
      Đã điều chỉnh
    </span>
  );
}

/** Nút mở Popover giải thích đóng góp từng nguồn bằng chứng và thông tin điểm chỉnh tay của một kỹ năng. */
export function SourceContributionPopover({
  skillName,
  sources,
  manual,
}: {
  skillName: string;
  sources?: SourceContribution[];
  manual?: ManualScore | null;
  verifiedScore?: number | null;
}) {
  const validSources = Array.isArray(sources) ? sources.filter(isValidSourceContribution) : [];
  const validManual =
    manual &&
    typeof manual === "object" &&
    typeof manual.score === "number" &&
    Number.isFinite(manual.score)
      ? manual
      : null;

  if (validSources.length === 0 && !validManual) {
    return null;
  }

  const resolvedSkillName = skillName.trim() || "kỹ năng";
  const manualReason =
    validManual && typeof validManual.reason === "string" && validManual.reason.trim()
      ? validManual.reason.trim()
      : "—";

  return (
    <Popover.Root>
      <Popover.Trigger
        type="button"
        aria-label={`Nguồn điểm ${resolvedSkillName}`}
        className="inline-flex min-h-11 min-w-11 cursor-pointer items-center gap-1 rounded-lg px-2 text-xs font-medium text-[#475569] transition-colors duration-150 hover:bg-[#FFF1F2] hover:text-[#B4232D] focus-visible:ring-2 focus-visible:ring-[#B4232D] focus-visible:ring-offset-2 focus-visible:outline-none data-[popup-open]:bg-[#FFF1F2] data-[popup-open]:text-[#B4232D] motion-reduce:transition-none"
      >
        <Info className="size-3.5 shrink-0" aria-hidden="true" />
        <span>Nguồn điểm</span>
      </Popover.Trigger>

      <Popover.Portal>
        <Popover.Positioner
          side="bottom"
          align="end"
          sideOffset={8}
          collisionPadding={12}
          className="z-40 outline-none"
        >
          <Popover.Popup className="max-h-[min(28rem,var(--available-height,80dvh))] w-[min(22rem,calc(100vw-1.5rem))] origin-[var(--transform-origin)] space-y-3 overflow-y-auto rounded-xl border border-[#E2E8F0] bg-white p-4 text-[#334155] shadow-[0_12px_40px_rgb(15_23_42/0.12)] transition-[opacity,transform] duration-150 outline-none data-[ending-style]:scale-95 data-[ending-style]:opacity-0 data-[starting-style]:scale-95 data-[starting-style]:opacity-0 motion-reduce:transition-none">
            <Popover.Title className="break-words text-sm font-semibold text-heading">
              Điểm {resolvedSkillName} gồm
            </Popover.Title>

            {validSources.length > 0 ? (
              <div className="space-y-3">
                <ul className="space-y-2.5">
                  {validSources.map((item, index) => {
                    const sourceLabel =
                      (SOURCE_SHORT as Record<string, string | undefined>)[item.source] ??
                      item.source;
                    const shareWidth = clampPercent(item.share);

                    return (
                      <li key={`${item.source}-${index}`} className="space-y-1">
                        <div className="flex flex-wrap items-baseline justify-between gap-x-2 gap-y-0.5 text-xs">
                          <span className="font-semibold text-heading">{sourceLabel}</span>
                          <span className="font-semibold tabular-nums text-heading">
                            đóng góp {item.share.toFixed(1)}
                          </span>
                        </div>
                        <p className={`flex flex-wrap gap-x-2 gap-y-0.5 tabular-nums ${META}`}>
                          <span>điểm nguồn {item.score.toFixed(1)}</span>
                          <span aria-hidden="true">·</span>
                          <span>trọng số {item.weight}%</span>
                        </p>
                        <div
                          aria-hidden="true"
                          className="h-1.5 w-full overflow-hidden rounded-full bg-[#E2E8F0]"
                        >
                          <div
                            className="h-full rounded-full bg-[#B4232D] transition-all duration-200 motion-reduce:transition-none"
                            style={{ width: `${shareWidth}%` }}
                          />
                        </div>
                      </li>
                    );
                  })}
                </ul>

                <p className={META}>
                  Đóng góp = điểm nguồn × trọng số ÷ tổng trọng số của các nguồn có dữ liệu
                </p>
              </div>
            ) : null}

            {validManual ? (
              <div
                className={`space-y-1 rounded-lg border border-[#92400E]/20 p-3 text-xs leading-[18px] ${TONE.warning}`}
              >
                <p className="font-semibold">
                  Admin đã chỉnh điểm thành {validManual.score.toFixed(1)}
                </p>
                <p className="break-words">Lý do: {manualReason}</p>
                <p>Ngày chỉnh: {formatAdjustedDate(validManual.createdAt)}</p>
                <p>Điểm chỉnh tay thay cho điểm tính từ các nguồn.</p>
              </div>
            ) : null}
          </Popover.Popup>
        </Popover.Positioner>
      </Popover.Portal>
    </Popover.Root>
  );
}
