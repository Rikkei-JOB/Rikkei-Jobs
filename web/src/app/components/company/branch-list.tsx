"use client";

import * as React from "react";
import { BranchFormDialog } from "@/app/components/company/branch-form-dialog";
import { ConfirmDialog } from "@/app/components/job/confirm-dialog";
import { Alert } from "@/app/components/ui/alert";
import { Button } from "@/app/components/ui/button";
import { useChangeBranchStatus, useMyBranches } from "@/hooks/use-my-branches";
import type { Branch, BranchStatus } from "@/interface/branch";
import { getErrorMessage } from "@/services/api";

const DEACTIVATE_DESCRIPTION =
  "JD đang tuyển giữ nguyên địa điểm. Chi nhánh không còn chọn được cho JD mới; khi sửa hoặc gửi duyệt lại, JD đang gắn chi nhánh này phải chọn chi nhánh khác.";

/** Nội dung tab Chi nhánh trong hồ sơ công ty của HR; chỉ render khi tab đang mở. */
export function BranchList({ locked }: { locked: boolean }) {
  const { data: branches = [], error, isPending, refetch } = useMyBranches();
  const changeStatus = useChangeBranchStatus();

  // undefined: đóng hộp thoại; null: thêm mới; Branch: sửa chi nhánh đó.
  const [dialogBranch, setDialogBranch] = React.useState<Branch | null | undefined>(undefined);
  const [confirmBranch, setConfirmBranch] = React.useState<Branch | null>(null);
  const [pendingIds, setPendingIds] = React.useState<Set<string>>(() => new Set());
  const pendingSetRef = React.useRef<Set<string>>(new Set());
  const [statusMessage, setStatusMessage] = React.useState<string | null>(null);
  const [actionError, setActionError] = React.useState<string | null>(null);

  // Thông báo thành công tự ẩn sau 4s; lỗi giữ lại đến hành động kế tiếp.
  React.useEffect(() => {
    if (statusMessage === null) return;
    const timer = window.setTimeout(() => setStatusMessage(null), 4000);
    return () => window.clearTimeout(timer);
  }, [statusMessage]);

  function clearFeedback() {
    setStatusMessage(null);
    setActionError(null);
  }

  async function handleStatusChange(branch: Branch, status: BranchStatus) {
    if (pendingSetRef.current.has(branch.id)) return;
    pendingSetRef.current.add(branch.id);
    setPendingIds((prev) => new Set(prev).add(branch.id));
    clearFeedback();

    try {
      await changeStatus.mutateAsync({ id: branch.id, status });
      setStatusMessage(status === "INACTIVE" ? "Đã ngừng hoạt động chi nhánh" : "Đã mở lại chi nhánh");
    } catch (err) {
      setActionError(getErrorMessage(err));
    } finally {
      pendingSetRef.current.delete(branch.id);
      setPendingIds((prev) => {
        const next = new Set(prev);
        next.delete(branch.id);
        return next;
      });
      setConfirmBranch((current) => (current?.id === branch.id ? null : current));
    }
  }

  return (
    <section className="space-y-4 rounded-xl border border-border bg-white p-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="min-w-0 space-y-1">
          <h2 className="text-base font-semibold">Chi nhánh</h2>
          <p className="text-xs text-muted-foreground">
            Địa điểm làm việc của công ty. Khi tạo JD, HR chọn một chi nhánh.
          </p>
        </div>
        {locked ? null : (
          <Button
            type="button"
            size="sm"
            onClick={() => {
              clearFeedback();
              setDialogBranch(null);
            }}
          >
            Thêm chi nhánh
          </Button>
        )}
      </div>

      {locked ? (
        <p className="text-xs text-muted-foreground">
          Công ty đang bị khoá, bạn chỉ xem được danh sách chi nhánh.
        </p>
      ) : null}

      {statusMessage ? (
        <p role="status" className="text-xs text-emerald-700">
          {statusMessage}
        </p>
      ) : null}

      {actionError ? (
        <p role="alert" className="text-xs text-destructive">
          {actionError}
        </p>
      ) : null}

      {error ? (
        <Alert variant="destructive" className="flex items-center justify-between gap-2">
          <span>{getErrorMessage(error)}</span>
          <Button
            type="button"
            variant="outline"
            size="sm"
            onClick={() => {
              clearFeedback();
              void refetch();
            }}
          >
            Thử lại
          </Button>
        </Alert>
      ) : isPending ? (
        <p className="text-xs text-muted-foreground">Đang tải...</p>
      ) : branches.length === 0 ? (
        <p className="text-xs text-muted-foreground">Chưa có chi nhánh nào.</p>
      ) : (
        <ul className="divide-y divide-border rounded-lg border border-border bg-white">
          {branches.map((branch) => {
            const isActive = branch.status === "ACTIVE";
            const isRowPending = pendingIds.has(branch.id);
            const location = [branch.city, branch.address].filter(Boolean).join(" · ");

            return (
              <li
                key={branch.id}
                className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 px-4 py-3 text-sm"
              >
                <div className="min-w-0 w-full space-y-0.5 sm:w-auto sm:flex-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="font-semibold break-words">{branch.name}</span>
                    <span
                      className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-medium ${
                        isActive ? "bg-[#F0FDF4] text-[#166534]" : "bg-slate-100 text-[#475569]"
                      }`}
                    >
                      {isActive ? "Đang hoạt động" : "Ngừng hoạt động"}
                    </span>
                    {/* Chi nhánh cũ chưa có mã tỉnh: nhắc HR sửa để chọn tỉnh/thành. */}
                    {branch.provinceCode === null ? (
                      <span
                        title="Hãy sửa chi nhánh và chọn tỉnh/thành"
                        className="inline-flex items-center rounded-full bg-amber-50 px-2.5 py-0.5 text-xs font-medium text-amber-800"
                      >
                        Cần cập nhật tỉnh/thành
                      </span>
                    ) : null}
                  </div>
                  {location ? <p className="text-xs text-muted-foreground break-words">{location}</p> : null}
                </div>

                {locked ? null : (
                  <div className="flex flex-wrap items-center gap-2">
                    <Button
                      type="button"
                      variant="outline"
                      size="sm"
                      disabled={isRowPending}
                      aria-label={`Sửa chi nhánh ${branch.name}`}
                      onClick={() => {
                        clearFeedback();
                        setDialogBranch(branch);
                      }}
                    >
                      Sửa
                    </Button>
                    {isActive ? (
                      <Button
                        type="button"
                        variant="destructive"
                        size="sm"
                        disabled={isRowPending}
                        aria-label={`Ngừng hoạt động chi nhánh ${branch.name}`}
                        onClick={() => {
                          clearFeedback();
                          setConfirmBranch(branch);
                        }}
                      >
                        Ngừng hoạt động
                      </Button>
                    ) : (
                      <Button
                        type="button"
                        variant="outline"
                        size="sm"
                        disabled={isRowPending}
                        aria-label={`Mở lại chi nhánh ${branch.name}`}
                        onClick={() => void handleStatusChange(branch, "ACTIVE")}
                      >
                        Mở lại hoạt động
                      </Button>
                    )}
                  </div>
                )}
              </li>
            );
          })}
        </ul>
      )}

      {!locked && dialogBranch !== undefined ? (
        <BranchFormDialog
          branch={dialogBranch}
          onClose={() => setDialogBranch(undefined)}
          onDone={(message) => {
            setActionError(null);
            setStatusMessage(message);
          }}
        />
      ) : null}

      {!locked && confirmBranch ? (
        <ConfirmDialog
          title={`Ngừng hoạt động chi nhánh "${confirmBranch.name}"?`}
          description={DEACTIVATE_DESCRIPTION}
          confirmLabel="Ngừng hoạt động"
          destructive
          pending={pendingIds.has(confirmBranch.id)}
          onConfirm={() => void handleStatusChange(confirmBranch, "INACTIVE")}
          onCancel={() => {
            if (!pendingIds.has(confirmBranch.id)) {
              setConfirmBranch(null);
            }
          }}
        />
      ) : null}
    </section>
  );
}
