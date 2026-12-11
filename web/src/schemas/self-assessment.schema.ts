import { z } from "zod";
import type { SubmitSelfAssessmentPayload } from "@/interface/self-assessment";

/** Schema kiểm tra điểm và ghi chú của từng kỹ năng trong form tự đánh giá (DG-02). */
const selfAssessmentScoreSchema = z.object({
  skillId: z.string(),
  score: z
    .number({
      invalid_type_error: "Vui lòng chấm điểm cho kỹ năng này",
      required_error: "Vui lòng chấm điểm cho kỹ năng này",
    })
    .int("Điểm phải là số nguyên")
    .min(0, "Điểm từ 0 đến 100")
    .max(100, "Điểm từ 0 đến 100")
    .nullable()
    .refine((value) => value !== null, "Vui lòng chấm điểm cho kỹ năng này"),
  note: z.string().trim().max(1000, "Ghi chú tối đa 1000 ký tự"),
});

/** Schema kiểm tra toàn bộ form tự đánh giá năng lực. */
export const selfAssessmentSchema = z.object({
  scores: z.array(selfAssessmentScoreSchema),
});

export type SelfAssessmentValues = z.infer<typeof selfAssessmentSchema>;

/** Chuyển dữ liệu form hợp lệ thành payload gửi API, cắt khoảng trắng và bỏ field note khi rỗng. */
export function toSubmitPayload(
  templateId: string,
  values: SelfAssessmentValues,
): SubmitSelfAssessmentPayload {
  return {
    templateId,
    scores: values.scores.map((item) => {
      if (item.score === null || Number.isNaN(item.score)) {
        throw new Error(`Thiếu điểm cho kỹ năng ${item.skillId}`);
      }

      const trimmedNote = item.note.trim();
      if (trimmedNote.length === 0) {
        return {
          skillId: item.skillId,
          score: item.score,
        };
      }

      return {
        skillId: item.skillId,
        score: item.score,
        note: trimmedNote,
      };
    }),
  };
}
