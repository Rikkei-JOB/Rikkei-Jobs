"use client";

import { useMemo } from "react";
import { useProvinces } from "@/hooks/use-provinces";
import { ProvinceSelect, type ProvinceSelectProps } from "./province-select";

export interface ProvinceNameSelectProps extends Omit<ProvinceSelectProps, "value" | "onValueChange"> {
  /** Tên tỉnh đang lưu ở `city`; "" là chưa chọn. Tên lạ (không có trong danh mục) vẫn hiển thị nguyên chữ. */
  value: string;
  /** Gọi với tên tỉnh vừa chọn, "" khi xoá lựa chọn. */
  onValueChange(name: string): void;
}

// Chuẩn hoá NFC để tên lưu dạng tổ hợp (NFD, ví dụ dán từ macOS) vẫn khớp tên trong danh mục.
const key = (text: string) => text.normalize("NFC").trim().toLocaleLowerCase("vi");

/**
 * Ô chọn một tỉnh/thành cho trường lưu TÊN tỉnh (ví dụ `city` của công ty), dựa trên {@link ProvinceSelect} (làm việc với mã).
 * Chỉ đổi giá trị khi người dùng chọn hoặc xoá, nên mở form với tên cũ không làm form thay đổi.
 */
export function ProvinceNameSelect({ value, onValueChange, ...rest }: ProvinceNameSelectProps) {
  // Cùng queryKey với ProvinceSelect nên dùng chung cache, không gọi API thêm.
  const { data } = useProvinces();

  const code = useMemo(() => {
    if (!value.trim()) return "";
    const match = (data ?? []).find(p => key(p.name) === key(value));
    return match ? match.code : value;
  }, [data, value]);

  return <ProvinceSelect
    {...rest}
    value={code}
    onValueChange={next => onValueChange((data ?? []).find(p => p.code === next)?.name ?? "")}
  />;
}
