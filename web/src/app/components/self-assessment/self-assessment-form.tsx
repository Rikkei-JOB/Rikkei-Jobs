"use client";

import * as React from "react";
import { cn } from "cn";
import {
  Controller,
  set,
  useFieldArray,
  useForm,
  type Control,
  type FieldErrors,
  type Resolver,
} from "react-hook-form";
import type { z } from "zod";
import { Button } from "@/app/components/ui/button";
import { Input } from "@/app/components/ui/input";
import { Slider } from "@/app/components/ui/slider";
import { Textarea } from "@/app/components/ui/textarea";
import { zodResolver } from "@/helper/zod-resolver";
import type {
  SelfAssessmentSkill,
  SelfAssessmentTemplate,
  SubmitSelfAssessmentPayload,
} from "@/interface/self-assessment";
import {
  selfAssessmentSchema,
  toSubmitPayload,
  type SelfAssessmentValues,
} from "@/schemas/self-assessment.schema";

const MAX_NOTE_LENGTH = 1000;

export interface SelfAssessmentFormProps {
  template: SelfAssessmentTemplate;
  submitting: boolean;
  onSubmit: (payload: SubmitSelfAssessmentPayload) => void;
}

type SelfAssessmentFormValues = z.input<typeof selfAssessmentSchema>;

/**
 * Đổi khoá lỗi phẳng ("scores.0.score") từ `zodResolver` nội bộ sang cây lỗi lồng nhau
 * chuẩn của react-hook-form để hiển thị, focus và xoá lỗi từng ô chính xác.
 */
function createNestedResolver(
  baseResolver: Resolver<SelfAssessmentFormValues>,
): Resolver<SelfAssessmentFormValues, unknown, SelfAssessmentValues> {
  return async (values, context, options) => {
    const result = await baseResolver(values, context, options);
    const entries = Object.entries(result.errors);
    if (entries.length === 0) {
      return {
        values: result.values as SelfAssessmentValues,
        errors: {},
      };
    }
    const nestedErrors: Record<string, unknown> = {};
    for (const [path, error] of entries) {
      if (error) {
        set(nestedErrors, path, error);
      }
    }
    return {
      values: {},
      errors: nestedErrors as FieldErrors<SelfAssessmentFormValues>,
    };
  };
}

const formResolver = createNestedResolver(zodResolver(selfAssessmentSchema));

function toDefaultValues(
  template: SelfAssessmentTemplate,
): SelfAssessmentFormValues {
  return {
    scores: template.skills.map((skill) => ({
      skillId: skill.skillId,
      score: null,
      note: "",
    })),
  };
}

/** Form tự đánh giá năng lực theo danh sách kỹ năng của khung (DG-02). */
export function SelfAssessmentForm({
  template,
  submitting,
  onSubmit,
}: SelfAssessmentFormProps) {
  const { control, handleSubmit, reset } = useForm<
    SelfAssessmentFormValues,
    unknown,
    SelfAssessmentValues
  >({
    resolver: formResolver,
    defaultValues: toDefaultValues(template),
    shouldFocusError: true,
  });

  const { fields } = useFieldArray({
    control,
    name: "scores",
  });

  const lastTemplateIdRef = React.useRef(template.templateId);
  React.useEffect(() => {
    if (lastTemplateIdRef.current === template.templateId) {
      return;
    }
    lastTemplateIdRef.current = template.templateId;
    reset(toDefaultValues(template));
  }, [template, reset]);

  const submittingRef = React.useRef(submitting);
  const inFlightRef = React.useRef(false);
  React.useEffect(() => {
    submittingRef.current = submitting;
    if (!submitting) {
      inFlightRef.current = false;
    }
  }, [submitting]);

  function handleFormSubmit(event: React.FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (submitting || submittingRef.current || inFlightRef.current) {
      return;
    }
    inFlightRef.current = true;
    void handleSubmit((values) => {
      if (submitting || submittingRef.current) {
        return;
      }
      onSubmit(toSubmitPayload(template.templateId, values));
    })(event).finally(() => {
      // Giữ khoá qua lượt render hiện tại để prop `submitting` từ cha kịp chuyển sang `true`.
      setTimeout(() => {
        if (!submittingRef.current) {
          inFlightRef.current = false;
        }
      }, 0);
    });
  }

  return (
    <form onSubmit={handleFormSubmit} noValidate className="space-y-6">
      <p className="text-sm leading-relaxed text-[var(--body)]">
        Kéo thanh trượt hoặc nhập số từ 0 đến 100 cho từng kỹ năng. Điểm của bạn sẽ được so sánh với kết quả đo.
      </p>

      <ul className="space-y-4">
        {fields.map((field, index) => {
          const skill = template.skills[index];
          if (!skill) {
            return null;
          }
          return (
            <SkillScoreRow
              key={field.id}
              control={control}
              index={index}
              skill={skill}
              submitting={submitting}
            />
          );
        })}
      </ul>

      <div className="flex justify-end pt-2">
        <Button
          type="submit"
          size="lg"
          disabled={submitting}
          className="min-h-11 w-full bg-[var(--brand)] text-white hover:bg-[var(--brand-hover)] sm:w-auto"
        >
          {submitting ? "Đang gửi…" : "Gửi tự đánh giá"}
        </Button>
      </div>
    </form>
  );
}

interface SkillScoreRowProps {
  control: Control<SelfAssessmentFormValues, unknown, SelfAssessmentValues>;
  index: number;
  skill: SelfAssessmentSkill;
  submitting: boolean;
}

/** Một hàng kỹ năng gồm thanh trượt 0–100, ô nhập số đồng bộ hai chiều và ô ghi chú. */
function SkillScoreRow({ control, index, skill, submitting }: SkillScoreRowProps) {
  const scoreErrorId = `self-assessment-score-error-${skill.skillId}`;
  const noteErrorId = `self-assessment-note-error-${skill.skillId}`;

  return (
    <li className="rounded-xl border border-[var(--surface-border)] bg-[var(--surface)] p-4 shadow-[0_2px_8px_rgb(15_23_42/0.04)] md:p-6">
      <Controller
        control={control}
        name={`scores.${index}.score`}
        render={({ field: scoreField, fieldState: scoreState }) => {
          const rawScore = scoreField.value;
          const hasScore = rawScore !== null && !Number.isNaN(rawScore);
          const sliderValue = hasScore ? Math.min(100, Math.max(0, rawScore)) : null;
          const scoreError = scoreState.error?.message;

          return (
            <div>
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0">
                  <p className="text-base font-bold text-[var(--heading)] break-words">
                    {skill.name}
                  </p>
                  {skill.description ? (
                    <p className="mt-1 text-sm text-[var(--text-muted)] break-words">
                      {skill.description}
                    </p>
                  ) : null}
                </div>
                <span
                  className={cn(
                    "shrink-0 rounded-full px-3 py-1 text-xs tabular-nums",
                    hasScore
                      ? "bg-[var(--brand-soft)] font-semibold text-[var(--brand)]"
                      : "bg-slate-100 font-medium text-[var(--text-muted)]",
                  )}
                >
                  {hasScore ? `${rawScore}/100` : "Chưa chấm"}
                </span>
              </div>

              <div className="mt-4 flex items-center gap-3 sm:gap-4">
                <div className="min-w-0 flex-1">
                  <Slider
                    min={0}
                    max={100}
                    step={1}
                    value={sliderValue}
                    onValueChange={(nextScore) => scoreField.onChange(nextScore)}
                    disabled={submitting}
                    aria-label={`Điểm kỹ năng ${skill.name}`}
                    aria-invalid={Boolean(scoreError) || undefined}
                    aria-describedby={scoreError ? scoreErrorId : undefined}
                  />
                </div>
                <Input
                  ref={scoreField.ref}
                  name={scoreField.name}
                  type="number"
                  min={0}
                  max={100}
                  step={1}
                  inputMode="numeric"
                  disabled={submitting}
                  value={hasScore ? String(rawScore) : ""}
                  onBlur={scoreField.onBlur}
                  onChange={(event) => {
                    const text = event.target.value;
                    if (text === "") {
                      scoreField.onChange(null);
                      return;
                    }
                    const parsed = Number(text);
                    scoreField.onChange(Number.isNaN(parsed) ? null : parsed);
                  }}
                  aria-label={`Nhập điểm kỹ năng ${skill.name}`}
                  aria-invalid={Boolean(scoreError) || undefined}
                  aria-describedby={scoreError ? scoreErrorId : undefined}
                  className="w-20 shrink-0 text-center tabular-nums sm:w-24"
                />
              </div>

              {scoreError ? (
                <p
                  id={scoreErrorId}
                  role="alert"
                  className="mt-1.5 text-xs font-medium text-destructive"
                >
                  {scoreError}
                </p>
              ) : null}
            </div>
          );
        }}
      />

      <Controller
        control={control}
        name={`scores.${index}.note`}
        render={({ field: noteField, fieldState: noteState }) => {
          const noteValue = noteField.value ?? "";
          const noteError = noteState.error?.message;
          const overLimit = noteValue.trim().length > MAX_NOTE_LENGTH;

          return (
            <div className="mt-3 space-y-1.5">
              <Textarea
                ref={noteField.ref}
                name={noteField.name}
                rows={2}
                disabled={submitting}
                value={noteValue}
                onChange={noteField.onChange}
                onBlur={noteField.onBlur}
                placeholder="Ghi chú (không bắt buộc)"
                aria-label={`Ghi chú kỹ năng ${skill.name}`}
                aria-invalid={Boolean(noteError) || undefined}
                aria-describedby={noteError ? noteErrorId : undefined}
              />
              <div className="flex items-start justify-between gap-2">
                {noteError ? (
                  <p
                    id={noteErrorId}
                    role="alert"
                    className="text-xs font-medium text-destructive"
                  >
                    {noteError}
                  </p>
                ) : (
                  <span />
                )}
                <span
                  className={cn(
                    "shrink-0 text-xs tabular-nums",
                    overLimit
                      ? "font-medium text-destructive"
                      : "text-[var(--text-muted)]",
                  )}
                >
                  {`${noteValue.length}/${MAX_NOTE_LENGTH}`}
                </span>
              </div>
            </div>
          );
        }}
      />
    </li>
  );
}
