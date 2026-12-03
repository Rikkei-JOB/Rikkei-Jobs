import { PriorityBadge } from "@/app/components/gap-analysis/priority-badge";
import type { GapItem } from "@/interface/gap-analysis";

interface GapTableProps {
  items: GapItem[];
}

function formatScore(value: number) {
  return value.toLocaleString("vi-VN", { maximumFractionDigits: 2 });
}

/** Bảng danh sách kỹ năng còn thiếu theo thứ tự đã sắp xếp từ server. */
export function GapTable({ items }: GapTableProps) {
  return (
    <div
      role="region"
      aria-label="Bảng kỹ năng còn thiếu"
      tabIndex={0}
      className="overflow-x-auto rounded-xl border bg-card"
    >
      <table className="w-full min-w-[640px] text-sm">
        <caption className="sr-only">
          Kỹ năng còn thiếu so với mục tiêu, xếp theo mức thiếu giảm dần
        </caption>
        <thead>
          <tr className="border-b bg-muted/50 text-xs font-semibold text-muted-foreground">
            <th scope="col" className="px-4 py-3 text-left font-semibold">
              Kỹ năng
            </th>
            <th scope="col" className="px-4 py-3 text-right font-semibold">
              Yêu cầu
            </th>
            <th scope="col" className="px-4 py-3 text-right font-semibold">
              Hiện tại
            </th>
            <th scope="col" className="px-4 py-3 text-right font-semibold">
              Thiếu
            </th>
            <th scope="col" className="px-4 py-3 text-left font-semibold">
              Ưu tiên
            </th>
          </tr>
        </thead>
        <tbody className="divide-y divide-border">
          {items.map((item) => (
            <tr key={item.skill.id}>
              <td className="px-4 py-3 text-left align-top">
                <div className="flex flex-wrap items-center gap-2">
                  <span className="break-words font-semibold text-foreground">
                    {item.skill.name}
                  </span>
                  <span className="rounded border border-border px-1.5 py-0.5 text-[10px] text-muted-foreground">
                    {item.mandatory ? "bắt buộc" : "ưu tiên"}
                  </span>
                </div>
                <div className="mt-0.5 break-words text-xs text-muted-foreground">
                  {item.skill.code}
                </div>
              </td>
              <td className="px-4 py-3 text-right align-top tabular-nums">
                {formatScore(item.required)}
              </td>
              <td className="px-4 py-3 text-right align-top tabular-nums">
                {formatScore(item.current)}
              </td>
              <td className="px-4 py-3 text-right align-top font-semibold tabular-nums text-[#B91C1C]">
                {formatScore(item.gap)}
              </td>
              <td className="px-4 py-3 text-left align-top">
                <PriorityBadge priority={item.priority} />
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}
