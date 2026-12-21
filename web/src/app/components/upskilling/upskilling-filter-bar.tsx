"use client";

import { useEffect, useId, useRef, useState } from "react";
import { Button } from "@/app/components/ui/button";
import { Input } from "@/app/components/ui/input";
import { Label } from "@/app/components/ui/label";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { statusLabel } from "@/app/components/upskilling/upskilling-format";
import { useUpskillingFilters } from "@/app/components/upskilling/use-upskilling-filters";
import { useDebouncedValue } from "@/hooks/use-debounced-value";
import { useSkillCatalog } from "@/hooks/use-skill-catalog";
import type { UpskillingEnrollmentStatus } from "@/interface/upskilling";

const STATUS_VALUES: UpskillingEnrollmentStatus[] = ["ENROLLED", "IN_PROGRESS", "COMPLETED"];
const STATUS_OPTIONS = [
  { value: "", label: "Tất cả" },
  ...STATUS_VALUES.map((value) => ({ value, label: statusLabel(value) })),
];

interface TextFilterProps {
  label: string;
  /** Độ dài tối đa khớp cột tương ứng ở backend. */
  maxLength: number;
  /** Giá trị đang áp trong URL. */
  value: string;
  onCommit(value: string): void;
}

/** Ô chữ: gõ xong 400ms mới đẩy lên URL; URL đổi từ ngoài (mở link, xoá bộ lọc) thì đồng bộ lại ô. */
function TextFilter({ label, value, maxLength, onCommit }: TextFilterProps) {
  const id = useId();
  const [text, setText] = useState(value);
  const debounced = useDebouncedValue(text, 400);
  // Giá trị gần nhất do chính ô này đẩy lên URL, để không ghi đè chữ đang gõ dở khi URL cập nhật theo.
  const pushed = useRef(value);
  // Đặt khi người dùng gõ/dán, xoá khi đồng bộ từ URL hoặc sau khi commit. Phân biệt "người dùng đổi" với
  // "URL đổi từ ngoài" mà không so sánh giá trị, nên dán lại đúng giá trị cũ vừa xoá vẫn được áp.
  const dirty = useRef(false);

  useEffect(() => {
    if (value !== pushed.current) {
      pushed.current = value;
      dirty.current = false;
      setText(value);
    }
  }, [value]);

  useEffect(() => {
    // Chỉ commit khi người dùng đã gõ và chữ trong ô đã yên đủ 400ms (debounced khớp text).
    // Khi URL đổi từ ngoài (xoá bộ lọc), `debounced` còn giá trị cũ nhưng dirty=false nên không đẩy lại lên URL.
    if (!dirty.current || debounced !== text) return;
    dirty.current = false;
    const next = debounced.trim();
    if (next === value) return;
    pushed.current = next;
    onCommit(next);
  }, [debounced, text, value, onCommit]);

  return (
    <div className="space-y-1.5">
      <Label htmlFor={id}>{label}</Label>
      <Input id={id} type="text" value={text} maxLength={maxLength} onChange={(e) => { dirty.current = true; setText(e.target.value); }} autoComplete="off" />
    </div>
  );
}

/** Bốn bộ lọc của màn "Đào tạo bổ sung": lớp, khoá, trạng thái, kỹ năng. */
export function UpskillingFilterBar() {
  const { filters, setFilters } = useUpskillingFilters();
  const catalog = useSkillCatalog();
  const statusId = useId();
  const skillId = useId();
  const skillHintId = useId();

  const skillsReady = catalog.isSuccess;
  const skillOptions = [
    { value: "", label: "Tất cả" },
    ...(skillsReady ? catalog.data.map((s) => ({ value: s.id, label: s.name })) : []),
  ];
  // Kỹ năng đang chọn từ URL nhưng không có trong catalog vẫn phải hiện được trong ô.
  if (skillsReady && filters.skillId && !skillOptions.some((o) => o.value === filters.skillId)) {
    skillOptions.push({ value: filters.skillId, label: "Kỹ năng đã chọn" });
  }

  const hasFilter = Boolean(filters.classCode || filters.courseName || filters.status || filters.skillId);
  let skillHint: string | null = null;
  if (catalog.isError) skillHint = "Không tải được danh mục kỹ năng.";
  else if (catalog.isPending) skillHint = "Đang tải danh mục kỹ năng…";

  return (
    <section aria-label="Bộ lọc ứng viên" className="rounded-xl border border-border bg-card p-4">
      <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
        <TextFilter label="Lớp" maxLength={100} value={filters.classCode ?? ""} onCommit={(v) => setFilters({ classCode: v })} />
        <TextFilter label="Khoá" maxLength={255} value={filters.courseName ?? ""} onCommit={(v) => setFilters({ courseName: v })} />
        <div className="space-y-1.5">
          <Label htmlFor={statusId}>Trạng thái</Label>
          <SelectMenu
            id={statusId}
            value={filters.status ?? ""}
            options={STATUS_OPTIONS}
            onValueChange={(v) => setFilters({ status: (v || undefined) as UpskillingEnrollmentStatus | undefined })}
          />
        </div>
        <div className="space-y-1.5">
          <Label htmlFor={skillId}>Kỹ năng</Label>
          <SelectMenu
            id={skillId}
            value={filters.skillId ?? ""}
            options={skillOptions}
            disabled={!skillsReady}
            aria-describedby={skillHint ? skillHintId : undefined}
            onValueChange={(v) => setFilters({ skillId: v || undefined })}
          />
          {skillHint && (
            <p id={skillHintId} className="text-xs text-muted-foreground">
              {skillHint}
            </p>
          )}
        </div>
      </div>
      {hasFilter && (
        <div className="mt-3 flex justify-end">
          <Button
            type="button"
            variant="ghost"
            size="sm"
            onClick={() => setFilters({ classCode: undefined, courseName: undefined, status: undefined, skillId: undefined })}
          >
            Xoá bộ lọc
          </Button>
        </div>
      )}
    </section>
  );
}
