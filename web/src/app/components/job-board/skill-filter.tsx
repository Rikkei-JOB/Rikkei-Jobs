"use client";

import { useMemo } from "react";
import { Popover } from "@base-ui/react/popover";
import { ChevronDown } from "lucide-react";
import type { Skill } from "@/interface/skill";
import "@/app/components/ui/select-menu.css";

interface SkillFilterProps {
  catalog: Skill[];
  value: string[];
  onChange(ids: string[]): void;
}

/**
 * Bộ lọc chọn nhiều kỹ năng theo nhóm trên thanh lọc bảng việc làm.
 * Dùng Popover của Base UI để giữ hộp mở khi tích nhiều mục; nhận `catalog` từ component cha.
 */
export function SkillFilter({ catalog, value, onChange }: SkillFilterProps) {
  // Nhóm kỹ năng theo thứ tự xuất hiện đầu tiên của `group` trong danh mục.
  const groups = useMemo(() => {
    const map = new Map<string, Skill[]>();
    for (const skill of catalog) {
      const items = map.get(skill.group);
      if (items) items.push(skill);
      else map.set(skill.group, [skill]);
    }
    return Array.from(map.entries());
  }, [catalog]);

  // Chỉ đếm các id đang chọn thực sự nằm trong `catalog`.
  const selectedCount = useMemo(() => {
    const selected = new Set(value);
    const matched = new Set<string>();
    for (const skill of catalog) {
      if (selected.has(skill.id)) matched.add(skill.id);
    }
    return matched.size;
  }, [catalog, value]);

  /** Bật/tắt một kỹ năng, trả mảng mới giữ thứ tự theo `catalog` và không trùng lặp. */
  function toggle(id: string) {
    const next = new Set(value);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    onChange(catalog.filter(skill => next.delete(skill.id)).map(skill => skill.id));
  }

  return (
    <Popover.Root>
      <Popover.Trigger
        className="ui-select-trigger jb-filter-trigger"
        data-active={value.length > 0 || undefined}
        aria-label="Kỹ năng"
      >
        <span className="ui-select-value">{selectedCount > 0 ? `Kỹ năng (${selectedCount})` : "Kỹ năng"}</span>
        <span className="ui-select-chevron"><ChevronDown aria-hidden="true" /></span>
      </Popover.Trigger>
      <Popover.Portal>
        <Popover.Positioner
          className="jb-skill-overlay"
          side="bottom"
          align="start"
          sideOffset={6}
          collisionPadding={16}
        >
          <Popover.Popup className="jb-skill-popup">
            <Popover.Title className="sr-only">Chọn kỹ năng</Popover.Title>
            {catalog.length === 0 ? (
              <p>Chưa tải được danh mục kỹ năng.</p>
            ) : (
              groups.map(([group, skills]) => (
                <fieldset key={group} className="jb-skill-group">
                  <legend>{group}</legend>
                  {skills.map(skill => (
                    <label key={skill.id} className="jb-skill-option">
                      <input
                        type="checkbox"
                        checked={value.includes(skill.id)}
                        onChange={() => toggle(skill.id)}
                      />
                      {skill.name}
                    </label>
                  ))}
                </fieldset>
              ))
            )}
            {value.length > 0 && (
              <button type="button" className="jb-skill-clear" onClick={() => onChange([])}>
                Bỏ chọn tất cả
              </button>
            )}
          </Popover.Popup>
        </Popover.Positioner>
      </Popover.Portal>
    </Popover.Root>
  );
}
