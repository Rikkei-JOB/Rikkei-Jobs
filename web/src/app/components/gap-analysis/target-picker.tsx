"use client";

import { cn } from "cn";

import { Alert } from "@/app/components/ui/alert";
import { useSetTarget } from "@/hooks/use-gap-analysis";
import type { TargetPosition } from "@/interface/gap-analysis";
import { getErrorMessage } from "@/services/api";

interface TargetPickerProps {
  positions: TargetPosition[];
  currentPositionId: string | null;
  onChosen?: () => void;
}

/** Bộ chọn vị trí mục tiêu dạng thẻ radio; lưu ngay khi chọn. */
export function TargetPicker({ positions, currentPositionId, onChosen }: TargetPickerProps) {
  const mutation = useSetTarget();

  function handleChange(positionId: string) {
    if (positionId === currentPositionId) return;
    mutation.mutate({ positionId }, { onSuccess: () => onChosen?.() });
  }

  return (
    <fieldset className="space-y-3" aria-busy={mutation.isPending}>
      <legend className="text-base font-semibold">Chọn vị trí mục tiêu</legend>
      <p className="text-sm text-muted-foreground">
        Hệ thống so sánh kỹ năng đã xác minh của bạn với yêu cầu của vị trí.
      </p>

      {positions.length === 0 ? (
        <p className="text-sm text-muted-foreground">Chưa có vị trí mục tiêu nào.</p>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2">
          {positions.map((position) => {
            const selected = position.id === currentPositionId;
            return (
              <label
                key={position.id}
                className={cn(
                  "relative flex min-h-11 cursor-pointer flex-col gap-1 rounded-xl border bg-card p-4",
                  "has-[:checked]:border-primary has-[:checked]:ring-2 has-[:checked]:ring-primary/30",
                  "has-[:focus-visible]:ring-2 has-[:focus-visible]:ring-ring",
                  mutation.isPending && "cursor-not-allowed opacity-70",
                )}
              >
                <input
                  type="radio"
                  name="target-position"
                  className="sr-only"
                  checked={selected}
                  disabled={mutation.isPending}
                  onChange={() => handleChange(position.id)}
                />
                <span className="font-bold">{position.name}</span>
                {position.description ? (
                  <span className="text-sm text-muted-foreground">{position.description}</span>
                ) : null}
                <span className="text-xs text-muted-foreground">{position.skillCount} kỹ năng</span>
                {selected ? (
                  <span className="mt-1 w-fit rounded border border-primary/40 bg-primary/10 px-1.5 py-0.5 text-xs font-medium text-primary">
                    Mục tiêu hiện tại
                  </span>
                ) : null}
              </label>
            );
          })}
        </div>
      )}

      {mutation.isPending ? (
        <p role="status" className="text-sm text-muted-foreground">
          Đang lưu mục tiêu…
        </p>
      ) : null}
      {mutation.isError ? <Alert variant="destructive">{getErrorMessage(mutation.error)}</Alert> : null}
    </fieldset>
  );
}
