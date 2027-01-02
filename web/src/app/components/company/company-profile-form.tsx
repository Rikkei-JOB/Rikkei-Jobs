"use client";

import * as React from "react";
import { Controller, useForm } from "react-hook-form";
import { SelectMenu } from "@/app/components/ui/select-menu";
import { Button } from "@/app/components/ui/button";
import { Input } from "@/app/components/ui/input";
import { FormField } from "@/app/components/auth/form-field";
import { CompanyLogoField } from "@/app/components/company/company-logo-field";
import { ProvinceNameSelect } from "@/app/components/province/province-name-select";
import { ImageGalleryField } from "@/app/components/media/image-gallery-field";
import { RichTextEditor } from "@/app/components/rich-text/rich-text-editor";
import { zodResolver } from "@/helper/zod-resolver";
import { useUpdateMyCompany } from "@/hooks/use-my-company";
import {
  COMPANY_SIZES,
  companyProfileSchema,
  MAX_COMPANY_DESCRIPTION_LENGTH,
  toUpdatePayload,
  type CompanyProfileValues,
} from "@/schemas/company.schema";
import { ApiError, getErrorMessage } from "@/services/api";
import type { Company } from "@/interface/company";

interface CompanyProfileFormProps {
  company: Company;
  disabled: boolean;
  /** Tab đang mở; hai khối đầu luôn nằm trong DOM (chỉ ẩn) để chữ đang gõ không mất khi đổi tab. */
  tab: CompanyTab;
  /** Yêu cầu trang cha chuyển sang tab có ô bị lỗi. */
  onTabChange: (tab: CompanyTab) => void;
  /** Báo cho trang cha khi form có thay đổi chưa lưu. */
  onDirtyChange?: (dirty: boolean) => void;
}

export type CompanyTab = "intro" | "contact" | "branches" | "jobs";

function toFormValues(company: Company): CompanyProfileValues {
  return {
    name: company.name,
    industry: company.industry ?? "",
    size: company.size ?? "",
    address: company.address ?? "",
    city: company.city ?? "",
    website: company.website ?? "",
    // Giữ nguyên chuỗi gốc từ server (editor tự đổi văn bản thuần cũ thành đoạn mà không làm form dirty).
    description: company.description ?? "",
    images: company.images ?? [],
  };
}

const FIELDS = ["name", "industry", "size", "address", "city", "website", "description", "images"] as const;
const CONTACT_FIELDS: readonly string[] = ["address", "city", "website"];

export function CompanyProfileForm({ company, disabled, tab, onTabChange, onDirtyChange }: CompanyProfileFormProps) {
  const {
    register,
    control,
    handleSubmit,
    reset,
    setError,
    formState: { errors, isDirty },
  } = useForm<CompanyProfileValues>({
    resolver: zodResolver(companyProfileSchema),
    defaultValues: toFormValues(company),
  });
  const update = useUpdateMyCompany();
  React.useEffect(() => {
    onDirtyChange?.(isDirty);
  }, [isDirty, onDirtyChange]);
  const [savedAt, setSavedAt] = React.useState<Date | null>(null);
  const [formError, setFormError] = React.useState<string | null>(null);
  const [uploadingImages, setUploadingImages] = React.useState(false);

  // Đồng bộ form khi dữ liệu từ server (hoặc sau khi đổi logo) thay đổi, nhưng giữ các ô HR đang sửa dở.
  React.useEffect(() => {
    reset(toFormValues(company), { keepDirtyValues: true });
  }, [company, reset]);

  function showTabOf(fields: string[]) {
    if (fields.length === 0) return;
    onTabChange(fields.every((f) => CONTACT_FIELDS.includes(f)) ? "contact" : "intro");
  }

  function onSubmit(values: CompanyProfileValues) {
    if (uploadingImages) return;
    setSavedAt(null);
    setFormError(null);
    update.mutate(toUpdatePayload(values), {
      onSuccess: (updated) => {
        // Form về trạng thái sạch với giá trị server vừa lưu (không còn "dirty" cũ).
        reset(toFormValues(updated));
        setSavedAt(new Date());
      },
      onError: (error) => {
        if (error instanceof ApiError && error.code === "VALIDATION_ERROR" && error.errors) {
          const fieldErrors = error.errors as Record<string, string>;
          const assigned: string[] = [];
          for (const field of FIELDS) {
            if (fieldErrors[field]) {
              setError(field, { message: fieldErrors[field] });
              assigned.push(field);
            }
          }
          if (assigned.length > 0) {
            showTabOf(assigned);
            return;
          }
        }
        setFormError(getErrorMessage(error));
      },
    });
  }

  const cardClass = "space-y-4 rounded-xl border border-border bg-white p-4";

  return (
    <form
      onSubmit={handleSubmit(onSubmit, (invalid) => showTabOf(Object.keys(invalid)))}
      noValidate
      className={tab === "intro" || tab === "contact" ? "space-y-4" : "hidden"}
    >
      <section className={tab === "intro" ? cardClass : "hidden"}>
        <div><h2 className="text-xl font-semibold">Thông tin cơ bản</h2><p className="mt-2 text-sm text-muted-foreground">Tên, lĩnh vực hoạt động và quy mô doanh nghiệp.</p></div>
        <CompanyLogoField company={company} disabled={disabled} />
        <FormField label="Tên công ty *" htmlFor="name" error={errors.name?.message}>
          <Input id="name" disabled={disabled} aria-invalid={Boolean(errors.name)} {...register("name")} />
        </FormField>
        <div className="grid gap-4 sm:grid-cols-2">
          <FormField label="Ngành" htmlFor="industry" error={errors.industry?.message}>
            <Input id="industry" disabled={disabled} aria-invalid={Boolean(errors.industry)} {...register("industry")} />
          </FormField>
          <FormField label="Quy mô" htmlFor="size" error={errors.size?.message}>
            <Controller
              name="size"
              control={control}
              render={({ field }) => (
                <SelectMenu
                  id="size"
                  disabled={disabled}
                  value={field.value ?? ""}
                  onValueChange={field.onChange}
                  onBlur={field.onBlur}
                  className="ui-select-trigger h-7 min-h-7 rounded-md px-2 text-sm md:text-xs"
                  options={[{ value: "", label: "Chưa chọn" }, ...COMPANY_SIZES.map((s) => ({ value: s, label: `${s} nhân sự` }))]}
                />
              )}
            />
          </FormField>
        </div>
        <h2 className="border-t pt-6 text-xl font-semibold">Giới thiệu doanh nghiệp</h2>
        <FormField label="Giới thiệu" htmlFor="description" error={errors.description?.message}>
          <Controller
            name="description"
            control={control}
            render={({ field }) => (
              <RichTextEditor
                id="description"
                label="Giới thiệu"
                value={field.value ?? ""}
                onChange={field.onChange}
                onBlur={field.onBlur}
                disabled={disabled}
                invalid={Boolean(errors.description)}
                maxLength={MAX_COMPANY_DESCRIPTION_LENGTH}
              />
            )}
          />
        </FormField>
        <FormField label="Ảnh giới thiệu công ty" htmlFor="images" error={errors.images?.message}>
          <Controller
            name="images"
            control={control}
            render={({ field }) => (
              <ImageGalleryField
                id="images"
                altPrefix="Ảnh giới thiệu công ty"
                value={field.value ?? []}
                onChange={field.onChange}
                onBlur={field.onBlur}
                disabled={disabled}
                invalid={Boolean(errors.images)}
                describedBy={errors.images ? "images-error" : undefined}
                onUploadingChange={setUploadingImages}
              />
            )}
          />
        </FormField>
      </section>

      <section className={tab === "contact" ? cardClass : "hidden"}>
        <h2 className="text-xl font-semibold">Địa chỉ và liên hệ</h2>
        <FormField label="Địa chỉ" htmlFor="address" error={errors.address?.message}>
          <Input id="address" disabled={disabled} aria-invalid={Boolean(errors.address)} {...register("address")} />
        </FormField>
        <div className="grid gap-4 sm:grid-cols-2">
          <FormField label="Tỉnh/Thành phố" htmlFor="city" error={errors.city?.message}>
            <Controller
              name="city"
              control={control}
              render={({ field }) => (
                <ProvinceNameSelect
                  id="city"
                  name={field.name}
                  value={field.value}
                  onValueChange={field.onChange}
                  onBlur={field.onBlur}
                  inputRef={field.ref}
                  disabled={disabled}
                  clearable
                  aria-invalid={Boolean(errors.city)}
                />
              )}
            />
          </FormField>
          <FormField label="Website" htmlFor="website" error={errors.website?.message}>
            <Input
              id="website"
              placeholder="https://"
              disabled={disabled}
              aria-invalid={Boolean(errors.website)}
              {...register("website")}
            />
          </FormField>
        </div>
      </section>

      <div className="sticky bottom-0 z-10 flex flex-wrap items-center justify-between gap-2 rounded-xl border border-border bg-white px-4 py-3 shadow-sm">
        <div role="status" className="text-xs">
          {uploadingImages ? (
            <span className="text-muted-foreground">Đang tải ảnh lên, chờ xong rồi lưu</span>
          ) : isDirty ? (
            <span className="text-amber-700">Có thay đổi chưa lưu</span>
          ) : savedAt && !update.isPending ? (
            <span className="text-emerald-700">Đã lưu lúc {savedAt.toLocaleTimeString("vi-VN", { hour: "2-digit", minute: "2-digit" })}</span>
          ) : null}
          {formError ? (
            <p role="alert" className="text-destructive">
              {formError}
            </p>
          ) : null}
        </div>
        <Button type="submit" disabled={disabled || update.isPending || uploadingImages}>
          {update.isPending ? (
            <>
              <span
                aria-hidden="true"
                className="size-3 animate-spin rounded-full border-2 border-current border-t-transparent"
              />
              Đang lưu...
            </>
          ) : (
            "Lưu thay đổi"
          )}
        </Button>
      </div>
    </form>
  );
}
