"use client";

import { X } from "lucide-react";

export interface FilterChip { key: string; label: string; onRemove(): void }

/** Danh sách bộ lọc đang bật; mỗi chip có nút bỏ riêng để người dùng biết bỏ cái nào thì ra kết quả. */
export function FilterChips({ chips }: { chips: FilterChip[] }) {
  if (chips.length === 0) return null;
  return <ul className="jb-chips" aria-label="Bộ lọc đang bật">
    {chips.map(chip => <li key={chip.key}><span className="jb-chip">{chip.label}
      <button type="button" aria-label={`Bỏ lọc: ${chip.label}`} onClick={chip.onRemove}><X aria-hidden="true" /></button></span></li>)}
  </ul>;
}
