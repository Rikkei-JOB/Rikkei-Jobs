"use client"

import * as React from "react"
import { Controller, useWatch, type UseFormReturn } from "react-hook-form"
import { ImageGalleryField } from "@/app/components/media/image-gallery-field"
import { ProvinceMultiSelect } from "@/app/components/province/province-multi-select"
import { RichTextEditor } from "@/app/components/rich-text/rich-text-editor"
import { SelectMenu } from "@/app/components/ui/select-menu"
import { FormField } from "@/app/components/auth/form-field"
import { Input } from "@/app/components/ui/input"
import { LEVEL_LABEL, TYPE_LABEL, WORK_MODE_LABEL } from "@/app/components/job/job-labels"
import {
  JOB_LEVELS,
  JOB_TYPES,
  MAX_BENEFITS_LENGTH,
  MAX_DESCRIPTION_LENGTH,
  MAX_REQUIREMENTS_LENGTH,
  WORK_MODES,
  todayInVietnam,
  type JobFormField,
  type JobFormValues,
} from "@/schemas/job.schema"

type GeneralField = Exclude<JobFormField, "skills">

const vnd = new Intl.NumberFormat("vi-VN")

/** "12000000" -> "12.000.000 ₫"; chuỗi không phải số nguyên không âm -> null. */
function formatSalary(value: string): string | null {
  const trimmed = value.trim()
  return /^\d+$/.test(trimmed) ? `${vnd.format(Number(trimmed))} ₫` : null
}

/** Bước 1 — Thông tin chung, một cột theo thứ tự §5.2. Ô có dấu * là bắt buộc khi gửi duyệt. */
export function JobGeneralStep({
  form,
  legacyCity,
  onUploadingChange,
}: {
  form: UseFormReturn<JobFormValues>
  /** Địa điểm cũ (city) của JD chưa có tỉnh; null với JD mới. */
  legacyCity: string | null
  /** Báo form cha còn ảnh đang tải để khoá nút lưu. */
  onUploadingChange?: (uploading: boolean) => void
}) {
  const {
    register,
    control,
    formState: { errors },
  } = form
  const jobType = useWatch({ control, name: "type" })
  const [salaryMin, salaryMax] = useWatch({ control, name: ["salaryMin", "salaryMax"] })
  const provinceCodes = useWatch({ control, name: "provinceCodes" }) ?? []
  const rootRef = React.useRef<HTMLDivElement | null>(null)
  const [fieldsetDisabled, setFieldsetDisabled] = React.useState(false)

  // CKEditor dùng div contenteditable nên không tự thừa kế trạng thái disabled của <fieldset> bao ngoài.
  React.useEffect(() => {
    const fieldset = rootRef.current?.closest("fieldset")
    if (!fieldset) return
    const sync = () => setFieldsetDisabled(fieldset.disabled)
    sync()
    const observer = new MutationObserver(sync)
    observer.observe(fieldset, { attributes: true, attributeFilter: ["disabled"] })
    return () => observer.disconnect()
  }, [])

  const field = (name: GeneralField) => ({
    id: `job-${name}`,
    "aria-invalid": Boolean(errors[name]),
    "aria-describedby": errors[name] ? `job-${name}-error` : undefined,
    ...register(name),
  })
  const error = (name: GeneralField) => errors[name]?.message

  return (
    <div ref={rootRef} className="space-y-4">
      <FormField label="Tiêu đề *" htmlFor="job-title" error={error("title")}>
        <Input placeholder="Ví dụ: Junior Backend Developer (Java/Spring Boot)" {...field("title")} />
      </FormField>

      <div className="grid gap-4 sm:grid-cols-3">
        <FormField label="Vị trí *" htmlFor="job-position" error={error("position")}>
          <Input placeholder="Ví dụ: Backend Developer" {...field("position")} />
        </FormField>
        <FormField label="Cấp độ *" htmlFor="job-level" error={error("level")}>
          <Controller
            name="level"
            control={control}
            render={({ field: f }) => (
              <SelectMenu
                id={`job-level`}
                aria-invalid={Boolean(errors.level)}
                aria-describedby={errors.level ? `job-level-error` : undefined}
                value={f.value ?? ""}
                onValueChange={f.onChange}
                onBlur={f.onBlur}
                className="ui-select-trigger h-7 min-h-7 rounded-md px-2 text-sm md:text-xs"
                options={[{ value: "", label: "Chưa chọn" }, ...JOB_LEVELS.map((v) => ({ value: v, label: LEVEL_LABEL[v] }))]}
              />
            )}
          />
        </FormField>
        <FormField label="Loại hình *" htmlFor="job-type" error={error("type")}>
          <Controller
            name="type"
            control={control}
            render={({ field: f }) => (
              <SelectMenu
                id={`job-type`}
                aria-invalid={Boolean(errors.type)}
                aria-describedby={errors.type ? `job-type-error` : undefined}
                value={f.value ?? ""}
                onValueChange={f.onChange}
                onBlur={f.onBlur}
                className="ui-select-trigger h-7 min-h-7 rounded-md px-2 text-sm md:text-xs"
                options={[{ value: "", label: "Chưa chọn" }, ...JOB_TYPES.map((v) => ({ value: v, label: TYPE_LABEL[v] }))]}
              />
            )}
          />
        </FormField>
      </div>

      {jobType === "INTERNSHIP" && <div className="grid gap-4 sm:grid-cols-2">
        <FormField label="Đợt mong muốn" htmlFor="job-preferredBatch" error={error("preferredBatch")}>
          <Input placeholder="Ví dụ: IOC-JB-2026-12" {...field("preferredBatch")} />
        </FormField>
        <FormField label="Thời lượng (tuần)" htmlFor="job-durationWeeks" error={error("durationWeeks")}>
          <Input inputMode="numeric" placeholder="Ví dụ: 12" {...field("durationWeeks")} />
        </FormField>
      </div>}
      <div className="grid gap-4 sm:grid-cols-3">
        <FormField label="Lương từ (VND)" htmlFor="job-salaryMin" error={error("salaryMin")}>
          <Input inputMode="numeric" placeholder="12000000" {...field("salaryMin")} />
          {formatSalary(salaryMin) ? <p className="text-xs text-muted-foreground">{formatSalary(salaryMin)}</p> : null}
        </FormField>
        <FormField label="đến (VND)" htmlFor="job-salaryMax" error={error("salaryMax")}>
          <Input inputMode="numeric" placeholder="20000000" {...field("salaryMax")} />
          {formatSalary(salaryMax) ? <p className="text-xs text-muted-foreground">{formatSalary(salaryMax)}</p> : null}
        </FormField>
        <FormField label="Hình thức *" htmlFor="job-workMode" error={error("workMode")}>
          <Controller
            name="workMode"
            control={control}
            render={({ field: f }) => (
              <SelectMenu
                id={`job-workMode`}
                aria-invalid={Boolean(errors.workMode)}
                aria-describedby={errors.workMode ? `job-workMode-error` : undefined}
                value={f.value ?? ""}
                onValueChange={f.onChange}
                onBlur={f.onBlur}
                className="ui-select-trigger h-7 min-h-7 rounded-md px-2 text-sm md:text-xs"
                options={[{ value: "", label: "Chưa chọn" }, ...WORK_MODES.map((v) => ({ value: v, label: WORK_MODE_LABEL[v] }))]}
              />
            )}
          />
        </FormField>
      </div>

      <FormField label="Tỉnh/Thành phố *" htmlFor="job-provinceCodes" error={errors.provinceCodes?.message}>
        <Controller
          name="provinceCodes"
          control={control}
          render={({ field: f }) => (
            <ProvinceMultiSelect
              id="job-provinceCodes"
              name={f.name}
              value={f.value ?? []}
              onValueChange={f.onChange}
              onBlur={f.onBlur}
              aria-invalid={Boolean(errors.provinceCodes)}
              aria-describedby={errors.provinceCodes ? "job-provinceCodes-error" : undefined}
            />
          )}
        />
        <p className="text-xs text-muted-foreground">
          Chọn một hoặc nhiều tỉnh/thành đang tuyển. Chi nhánh cụ thể được chọn khi lên lịch phỏng vấn.
        </p>
        {provinceCodes.length === 0 && legacyCity ? (
          <p className="text-xs text-amber-700">
            JD này đang ghi địa điểm cũ: {legacyCity}. Hãy chọn tỉnh/thành để cập nhật.
          </p>
        ) : null}
      </FormField>

      <div className="grid gap-4 sm:grid-cols-2">
        <FormField label="Số lượng *" htmlFor="job-quantity" error={error("quantity")}>
          <Input inputMode="numeric" placeholder="1" {...field("quantity")} />
        </FormField>
        <FormField label="Hạn nộp *" htmlFor="job-deadline" error={error("deadline")}>
          <Input type="date" min={todayInVietnam()} {...field("deadline")} />
        </FormField>
      </div>

      <FormField label="Mô tả công việc *" htmlFor="job-description" error={error("description")}>
        <Controller
          name="description"
          control={control}
          render={({ field: f }) => (
            <RichTextEditor
              id="job-description"
              label="Mô tả công việc"
              value={f.value ?? ""}
              onChange={f.onChange}
              onBlur={f.onBlur}
              disabled={fieldsetDisabled}
              invalid={Boolean(errors.description)}
              maxLength={MAX_DESCRIPTION_LENGTH}
            />
          )}
        />
      </FormField>

      {/* Không hiện nhãn (ô tự nói rõ bằng nút "Thêm ảnh"); giữ tên nhóm cho trình đọc màn hình và chỗ báo lỗi dưới ô. */}
      <div role="group" aria-label="Ảnh của JD" className="space-y-2">
        <Controller
          name="images"
          control={control}
          render={({ field: f }) => (
            <ImageGalleryField
              id="job-images"
              altPrefix="Ảnh của JD"
              value={f.value ?? []}
              onChange={f.onChange}
              onBlur={f.onBlur}
              disabled={fieldsetDisabled}
              invalid={Boolean(errors.images)}
              describedBy={errors.images ? "job-images-error" : undefined}
              onUploadingChange={onUploadingChange}
            />
          )}
        />
        {errors.images?.message ? (
          <p id="job-images-error" role="alert" className="text-xs font-medium text-destructive">
            {errors.images.message}
          </p>
        ) : null}
      </div>

      <div className="grid gap-4 sm:grid-cols-2 [&>*]:min-w-0">
        <FormField label="Yêu cầu khác" htmlFor="job-requirements" error={error("requirements")}>
          <Controller
            name="requirements"
            control={control}
            render={({ field: f }) => (
              <RichTextEditor
                id="job-requirements"
                label="Yêu cầu khác"
                value={f.value ?? ""}
                onChange={f.onChange}
                onBlur={f.onBlur}
                disabled={fieldsetDisabled}
                invalid={Boolean(errors.requirements)}
                maxLength={MAX_REQUIREMENTS_LENGTH}
              />
            )}
          />
          <p className="text-xs text-muted-foreground">Ghi những yêu cầu không có trong danh mục kỹ năng, ví dụ tiếng Nhật N3.</p>
        </FormField>
        <FormField label="Quyền lợi" htmlFor="job-benefits" error={error("benefits")}>
          <Controller
            name="benefits"
            control={control}
            render={({ field: f }) => (
              <RichTextEditor
                id="job-benefits"
                label="Quyền lợi"
                value={f.value ?? ""}
                onChange={f.onChange}
                onBlur={f.onBlur}
                disabled={fieldsetDisabled}
                invalid={Boolean(errors.benefits)}
                maxLength={MAX_BENEFITS_LENGTH}
              />
            )}
          />
        </FormField>
      </div>

      <p className="text-xs text-muted-foreground">* Bắt buộc khi gửi duyệt. Lưu nháp chỉ cần Tiêu đề.</p>
    </div>
  )
}
