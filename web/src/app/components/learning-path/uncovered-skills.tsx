import { UNCOVERED_REASON_LABEL } from "@/config/learning-step-status"
import type { UncoveredSkill } from "@/interface/learning-path"

/** Khối liệt kê các kỹ năng chưa có khoá bù trong lộ trình, kèm lý do bằng chữ. */
export function UncoveredSkills({ items }: { items: UncoveredSkill[] }) {
  if (items.length === 0) return null

  return (
    <section className="space-y-2 rounded-xl border bg-card p-4">
      <h3 className="text-base font-semibold">Chưa có khoá bù</h3>
      <ul className="space-y-1.5">
        {items.map((item) => (
          <li key={item.skill.id} className="break-words text-sm">
            <span className="font-medium">{item.skill.name}</span>
            <span className="text-muted-foreground"> · {UNCOVERED_REASON_LABEL[item.reason]}</span>
          </li>
        ))}
      </ul>
    </section>
  )
}
