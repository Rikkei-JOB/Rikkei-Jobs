"use client";

import "./skill-block-filter.css";
import * as React from "react";
import type { JSX } from "react";
import type { Skill } from "@/interface/skill";
import { groupSkills } from "@/lib/skill-groups";

export interface SkillBlockFilterProps {
  catalog: Skill[];
  value: string[];
  onChange(ids: string[]): void;
  isLoading?: boolean;
  isError?: boolean;
  onRetry?(): void;
}

/**
 * Bộ lọc kỹ năng chia thành các khối theo nhóm cho màn hình HR tìm ứng viên.
 * Mỗi kỹ năng là một nút bấm bật/tắt (`aria-pressed`), kết quả trả về giữ đúng thứ tự danh mục.
 */
export function SkillBlockFilter({
  catalog,
  value,
  onChange,
  isLoading = false,
  isError = false,
  onRetry,
}: SkillBlockFilterProps): JSX.Element {
  const baseId = React.useId();

  const selectedSet = React.useMemo(() => new Set(value), [value]);

  // Ẩn kỹ năng đã tắt (active === false) trừ khi đang nằm trong danh sách chọn; thiếu active coi là đang bật.
  const visibleCatalog = React.useMemo(
    () => catalog.filter((skill) => skill.active !== false || selectedSet.has(skill.id)),
    [catalog, selectedSet],
  );

  const groups = React.useMemo(() => groupSkills(visibleCatalog), [visibleCatalog]);

  // Đếm số id đang chọn thực sự thuộc danh mục hiển thị.
  const selectedCount = React.useMemo(() => {
    const matched = new Set<string>();
    for (const skill of visibleCatalog) {
      if (selectedSet.has(skill.id)) matched.add(skill.id);
    }
    return matched.size;
  }, [visibleCatalog, selectedSet]);

  /** Bật/tắt một kỹ năng và dựng lại mảng kết quả theo thứ tự `catalog`, không trùng lặp. */
  function toggle(id: string) {
    const next = new Set(value);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    onChange(catalog.filter((skill) => next.delete(skill.id)).map((skill) => skill.id));
  }

  return (
    <section className="sb basis-full" aria-label="Lọc theo kỹ năng">
      {isLoading ? (
        <p role="status" className="sb-status">
          Đang tải danh mục kỹ năng...
        </p>
      ) : isError ? (
        <div role="alert" className="sb-alert">
          <span>Không tải được danh mục kỹ năng.</span>
          {onRetry ? (
            <button type="button" className="sb-retry" onClick={onRetry}>
              Thử lại
            </button>
          ) : null}
        </div>
      ) : visibleCatalog.length === 0 ? (
        <p className="sb-empty">Chưa có kỹ năng trong danh mục.</p>
      ) : (
        <>
          <div className="sb-header">
            <span className="sb-title">Kỹ năng</span>
            <span className="sb-count">
              {selectedCount > 0 ? `Đã chọn ${selectedCount}` : "Chưa chọn kỹ năng nào"}
            </span>
            {selectedCount > 0 ? (
              <button type="button" className="sb-clear" onClick={() => onChange([])}>
                Bỏ chọn tất cả
              </button>
            ) : null}
          </div>

          <div className="sb-grid">
            {groups.map(([groupName, skills], index) => {
              const headingId = `${baseId}-group-${index}`;
              const groupSelectedCount = skills.filter((skill) => selectedSet.has(skill.id)).length;

              return (
                <div
                  key={groupName}
                  role="group"
                  aria-labelledby={headingId}
                  className="sb-block"
                >
                  <h3 id={headingId}>
                    <span>{groupName}</span>{" "}
                    <small>
                      {groupSelectedCount}/{skills.length}
                    </small>
                  </h3>
                  <div className="sb-chips">
                    {skills.map((skill) => (
                      <button
                        key={skill.id}
                        type="button"
                        className="sb-chip"
                        aria-pressed={selectedSet.has(skill.id)}
                        onClick={() => toggle(skill.id)}
                      >
                        {skill.name}
                      </button>
                    ))}
                  </div>
                </div>
              );
            })}
          </div>
        </>
      )}
    </section>
  );
}
