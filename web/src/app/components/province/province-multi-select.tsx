"use client";

import { useMemo, useState } from "react";
import { Combobox } from "@base-ui/react/combobox";
import { Check, ChevronDown, X } from "lucide-react";
import { useProvinces } from "@/hooks/use-provinces";
import { filterByQuery } from "@/helper/vietnamese-search";
import type { Province } from "@/interface/province";
import "../ui/select-menu.css";
import "./province-select.css";

export interface ProvinceMultiSelectProps {
  /** Danh sách mã tỉnh, theo thứ tự đã chọn. */
  value: string[];
  onValueChange(codes: string[]): void;
  id?: string;
  name?: string;
  disabled?: boolean;
  placeholder?: string;
  "aria-invalid"?: boolean;
  "aria-describedby"?: string;
  onBlur?(): void;
}

/**
 * Ô chọn NHIỀU tỉnh/thành: mỗi tỉnh đã chọn là một thẻ có nút bỏ chọn, gõ để lọc không dấu.
 * Dựa trên Combobox `multiple` của Base UI (Backspace xoá thẻ cuối, danh sách không đóng sau mỗi lần chọn).
 */
export function ProvinceMultiSelect({
  value, onValueChange, id, name, disabled, placeholder = "Chọn một hoặc nhiều tỉnh/thành", onBlur, ...aria
}: ProvinceMultiSelectProps) {
  const { data, isPending, isError, refetch } = useProvinces();
  const provinces = useMemo(() => data ?? [], [data]);
  const [query, setQuery] = useState("");

  // Mã trùng chỉ giữ một; mã lạ (không có trong danh mục) hiển thị chính mã đó và vẫn bỏ chọn được.
  const selected = useMemo<Province[]>(() => {
    const seen = new Set<string>();
    const result: Province[] = [];
    for (const code of value) {
      if (seen.has(code)) continue;
      seen.add(code);
      result.push(provinces.find(p => p.code === code) ?? { code, name: code });
    }
    return result;
  }, [provinces, value]);
  const filtered = useMemo(() => filterByQuery(provinces, query, p => p.name), [provinces, query]);

  if (isError) {
    return <div className="province-select-error" role="alert">
      <span>Không tải được danh sách tỉnh/thành</span>
      <button type="button" className="province-select-retry" onClick={() => void refetch()}>Thử lại</button>
    </div>;
  }

  const loading = isPending;
  return <Combobox.Root<Province, true>
    multiple
    items={provinces}
    filteredItems={filtered}
    value={selected}
    onValueChange={next => onValueChange(Array.from(new Set(next.map(p => p.code))))}
    onInputValueChange={(text, details) => setQuery(details.reason === "input-change" ? text : "")}
    onOpenChange={open => { if (!open) setQuery(""); }}
    itemToStringLabel={p => p.name}
    isItemEqualToValue={(a, b) => a.code === b.code}
    name={name}
    disabled={disabled || loading}
    modal={false}
  >
    <Combobox.Chips className="province-select-field province-multi-field">
      {selected.map(province => <Combobox.Chip key={province.code} className="province-multi-chip">
        <span className="province-multi-chip-text">{province.name}</span>
        <Combobox.ChipRemove className="province-multi-chip-remove" aria-label={`Bỏ chọn ${province.name}`}>
          <X aria-hidden="true" />
        </Combobox.ChipRemove>
      </Combobox.Chip>)}
      <Combobox.Input
        id={id}
        className="province-select-input province-multi-input"
        placeholder={loading ? "Đang tải danh sách…" : selected.length === 0 ? placeholder : ""}
        aria-invalid={aria["aria-invalid"] || undefined}
        aria-describedby={aria["aria-describedby"]}
        onBlur={onBlur}
      />
      <Combobox.Trigger className="province-select-chevron" aria-label="Mở danh sách tỉnh/thành" disabled={disabled || loading}>
        <ChevronDown aria-hidden="true" />
      </Combobox.Trigger>
    </Combobox.Chips>
    <Combobox.Portal>
      <Combobox.Positioner className="ui-select-positioner" side="bottom" align="start" sideOffset={6} collisionPadding={12}>
        <Combobox.Popup className="ui-select-popup province-select-popup">
          <Combobox.Empty className="province-select-empty">Không tìm thấy tỉnh/thành</Combobox.Empty>
          <Combobox.List className="ui-select-list">
            {(province: Province) => <Combobox.Item key={province.code} value={province} className="ui-select-item">
              <span className="ui-select-item-text">{province.name}</span>
              <Combobox.ItemIndicator className="ui-select-item-check"><Check aria-hidden="true" /></Combobox.ItemIndicator>
            </Combobox.Item>}
          </Combobox.List>
        </Combobox.Popup>
      </Combobox.Positioner>
    </Combobox.Portal>
  </Combobox.Root>;
}
