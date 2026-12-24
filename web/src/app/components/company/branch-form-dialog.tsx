"use client";

import * as React from "react";
import { Controller, useForm } from "react-hook-form";
import { FormField } from "@/app/components/auth/form-field";
import { ProvinceSelect } from "@/app/components/province/province-select";
import { FormDialog } from "@/app/components/profile/form-dialog";
import { Button } from "@/app/components/ui/button";
import { Input } from "@/app/components/ui/input";
import { zodResolver } from "@/helper/zod-resolver";
import { useCreateBranch, useUpdateBranch } from "@/hooks/use-my-branches";
import type { Branch } from "@/interface/branch";
import { BRANCH_FIELDS, branchSchema, toBranchPayload, type BranchValues } from "@/schemas/branch.schema";
import { ApiError, getErrorMessage } from "@/services/api";

interface BranchFormDialogProps {
  branch: Branch | null;
  onClose: () => void;
  onDone: (message: string) => void;
}

/** Hộp thêm/sửa chi nhánh công ty; chỉ render khi mở (đóng là unmount nên form tự reset). */
export function BranchFormDialog({ branch, onClose, onDone }: BranchFormDialogProps) {
  const isEditing = branch !== null;
  const createBranch = useCreateBranch();
  const updateBranch = useUpdateBranch();
  const isPending = createBranch.isPending || updateBranch.isPending;
  const submittingRef = React.useRef(false);
  const [formError, setFormError] = React.useState<string | null>(null);

  const {
    register,
    control,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<BranchValues>({
    resolver: zodResolver(branchSchema),
    defaultValues: {
      name: branch?.name ?? "",
      provinceCode: branch?.provinceCode ?? "",
      address: branch?.address ?? "",
    },
  });

  function handleClose() {
    if (isPending || submittingRef.current) return;
    onClose();
  }

  function handleServerError(error: unknown) {
    if (error instanceof ApiError && error.code === "VALIDATION_ERROR" && error.errors && typeof error.errors === "object") {
      const fieldErrors = error.errors as Record<string, unknown>;
      let assigned = false;
      for (const field of BRANCH_FIELDS) {
        const message = fieldErrors[field];
        if (typeof message === "string" && message.length > 0) {
          setError(field, { message });
          assigned = true;
        }
      }
      if (assigned) {
        return;
      }
    }

    if (error instanceof ApiError && error.status === 409) {
      setError("name", { message: "Tên chi nhánh đã tồn tại" });
      return;
    }

    setFormError(getErrorMessage(error));
  }

  function onSubmit(values: BranchValues) {
    if (isPending || submittingRef.current) return;
    submittingRef.current = true;
    setFormError(null);

    const payload = toBranchPayload(values);
    if (branch === null) {
      createBranch.mutate(payload, {
        onSuccess: () => {
          onDone("Đã thêm chi nhánh");
          onClose();
        },
        onError: handleServerError,
        onSettled: () => {
          submittingRef.current = false;
        },
      });
    } else {
      updateBranch.mutate(
        { id: branch.id, payload },
        {
          onSuccess: () => {
            onDone("Đã lưu chi nhánh");
            onClose();
          },
          onError: handleServerError,
          onSettled: () => {
            submittingRef.current = false;
          },
        },
      );
    }
  }

  return (
    <FormDialog title={isEditing ? "Sửa chi nhánh" : "Thêm chi nhánh"} onClose={handleClose}>
      {isEditing ? (
        <p className="-mt-2 mb-4 text-xs/relaxed text-muted-foreground">
          Địa chỉ mới chỉ áp dụng cho JD tạo hoặc lưu lại sau này; JD đã lưu giữ địa điểm cũ.
        </p>
      ) : null}

      <form
        onSubmit={(event) => {
          if (isPending || submittingRef.current) {
            event.preventDefault();
            return;
          }
          void handleSubmit(onSubmit)(event);
        }}
        noValidate
        className="space-y-4"
      >
        <FormField label="Tên chi nhánh *" htmlFor="branch-name" error={errors.name?.message}>
          <Input
            id="branch-name"
            disabled={isPending}
            aria-invalid={Boolean(errors.name)}
            aria-describedby={errors.name ? "branch-name-error" : undefined}
            {...register("name")}
          />
        </FormField>

        <FormField label="Tỉnh/Thành phố *" htmlFor="branch-province" error={errors.provinceCode?.message}>
          <Controller
            name="provinceCode"
            control={control}
            render={({ field }) => (
              <ProvinceSelect
                id="branch-province"
                name={field.name}
                value={field.value ?? ""}
                onValueChange={field.onChange}
                onBlur={field.onBlur}
                disabled={isPending}
                aria-invalid={Boolean(errors.provinceCode)}
                aria-describedby={errors.provinceCode ? "branch-province-error" : undefined}
              />
            )}
          />
          {isEditing && branch.provinceCode === null ? (
            <p className="mt-1 text-xs text-muted-foreground">Chi nhánh này chưa có tỉnh/thành, hãy chọn để lưu.</p>
          ) : null}
        </FormField>

        <FormField label="Địa chỉ *" htmlFor="branch-address" error={errors.address?.message}>
          <Input
            id="branch-address"
            disabled={isPending}
            aria-invalid={Boolean(errors.address)}
            aria-describedby={errors.address ? "branch-address-error" : undefined}
            {...register("address")}
          />
        </FormField>

        {formError ? (
          <p role="alert" className="text-xs text-destructive">
            {formError}
          </p>
        ) : null}

        <div className="flex justify-end gap-2">
          <Button type="button" variant="outline" disabled={isPending} onClick={handleClose}>
            Huỷ
          </Button>
          <Button type="submit" disabled={isPending}>
            {isPending ? "Đang lưu..." : isEditing ? "Lưu thay đổi" : "Thêm chi nhánh"}
          </Button>
        </div>
      </form>
    </FormDialog>
  );
}
