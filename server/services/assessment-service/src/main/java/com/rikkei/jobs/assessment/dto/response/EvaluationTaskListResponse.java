package com.rikkei.jobs.assessment.dto.response;

import com.rikkei.jobs.assessment.entity.EvaluationContext;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Danh sách người mentor cần đánh giá (DG-04); {@code remaining} là số phiếu chưa gửi trong {@code items}. */
public record EvaluationTaskListResponse(List<Item> items, long remaining) {

    /** TODO: chưa làm; DRAFT: nháp; SUBMITTED: đã gửi. */
    public enum Status { TODO, DRAFT, SUBMITTED }

    /**
     * @param batchId mã đợt thực tập bên lms-pm; null với phỏng vấn
     * @param title tên đợt hoặc tên vòng phỏng vấn
     * @param detail tên đề tài, hoặc vị trí và doanh nghiệp
     * @param dueAt hạn gửi phiếu: hết 7 ngày sau ngày kết thúc đợt, hoặc hết 3 ngày sau ngày phỏng vấn; null khi chưa có ngày
     * @param templateId mẫu phiếu sẽ dùng; null khi mentor phải tự chọn mẫu
     */
    public record Item(
            EvaluationContext context,
            UUID userId,
            String candidateName,
            String batchId,
            UUID interviewRoundId,
            String title,
            String detail,
            Instant dueAt,
            Status status,
            UUID evaluationId,
            UUID templateId) {}
}
