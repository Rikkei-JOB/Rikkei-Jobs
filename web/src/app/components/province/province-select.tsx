"use client";

import { useMemo, useState, type Ref } from "react";
import { Combobox } from "@base-ui/react/combobox";
import { Check, ChevronDown, X } from "lucide-react";
import { useProvinces } from "@/hooks/use-provinces";
import { filterByQuery } from "@/helper/vietnamese-search";
import type { Province } from "@/interface/province";
import "../ui/select-menu.css";
import "./province-select.css";

export interface ProvinceSelectProps {
  /** Mã tỉnh; "" là chưa chọn. */
  value: string;
  /** Gọi với mã tỉnh được chọn, "" khi xoá lựa chọn. */
  onValueChange(code: string): void;
  id?: string;
  name?: string;
  disabled?: boolean;
  placeholder?: string;
  clearable?: boolean;
  "aria-invalid"?: boolean;
  "aria-describedby"?: string;
  onBlur?(): void;
  /** Ref tới ô nhập, để form (react-hook-form) focus được ô này khi có lỗi. */
  inputRef?: Ref<HTMLInputElement>;
}

/**
 * Ô chọn MỘT tỉnh/thành, gõ để lọc không dấu. Dựa trên Combobox của Base UI
 * (bàn phím, trình đọc màn hình, input ẩn theo `name` do Base UI đảm nhiệm).
 */
export function ProvinceSelect({
  value, onValueChange, id, name, disabled, placeholder = "Chọn tỉnh/thành", clearable = false, onBlur, inputRef, ...aria
}: ProvinceSelectProps) {
  const { data, isPending, isError, refetch } = useProvinces();
  const provinces = useMemo(() => data ?? [], [data]);
  // Chữ người dùng đang gõ; rỗng nghĩa là hiện đủ danh sách (kể cả khi ô đang hiển thị tên tỉnh đã chọn).
  const [query, setQuery] = useState("");

  const selected = useMemo<Province | null>(() => {
    if (!value) return null;
    // Mã lạ (không có trong danh mục): hiển thị chính mã đó và vẫn cho chọn lại.
    return provinces.find(p => p.code === value) ?? { code: value, name: value };
  }, [provinces, value]);
  const filtered = useMemo(() => filterByQuery(provinces, query, p => p.name), [provinces, query]);

  if (isError) {
    const errorId = id ? `${id}-load-error` : undefined;
    // Giữ một ô (ẩn, đang khoá) mang `id` để nhãn của form vẫn trỏ tới ô thật và đọc kèm lý do lỗi.
    return <>
      {id && <input id={id} ref={inputRef} className="sr-only" disabled aria-describedby={errorId} />}
      <div className="province-select-error" role="alert">
        <span id={errorId}>Không tải được danh sách tỉnh/thành</span>
        <button type="button" className="province-select-retry" onClick={() => void refetch()}>Thử lại</button>
      </div>
    </>;
  }

  const loading = isPending;
  return <Combobox.Root<Province>
    items={provinces}
    filteredItems={filtered}
    value={selected}
    onValueChange={next => onValueChange(next ? next.code : "")}
    onInputValueChange={(text, details) => setQuery(details.reason === "input-change" ? text : "")}
    onOpenChange={open => { if (!open) setQuery(""); }}
    itemToStringLabel={p => p.name}
    isItemEqualToValue={(a, b) => a.code === b.code}
    name={name}
    disabled={disabled || loading}
    modal={false}
  >
    <div className="province-select-field">
      <Combobox.Input
        id={id}
        ref={inputRef}
        className="province-select-input"
        placeholder={loading ? "Đang tải danh sách…" : placeholder}
        aria-invalid={aria["aria-invalid"] || undefined}
        aria-describedby={aria["aria-describedby"]}
        onBlur={onBlur}
      />
      {clearable && selected && !disabled && <Combobox.Clear className="province-select-clear" aria-label="Xoá lựa chọn">
        <X aria-hidden="true" />
      </Combobox.Clear>}
      <Combobox.Trigger className="province-select-chevron" aria-label="Mở danh sách tỉnh/thành" disabled={disabled || loading}>
        <ChevronDown aria-hidden="true" />
      </Combobox.Trigger>
    </div>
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
