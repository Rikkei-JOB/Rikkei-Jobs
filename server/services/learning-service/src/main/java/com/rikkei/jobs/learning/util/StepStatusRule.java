package com.rikkei.jobs.learning.util;

import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.StepStatus;
import java.time.Instant;

/** Quy tắc suy ra trạng thái bước lộ trình từ ghi danh khoá học (hàm thuần, không phụ thuộc Spring). */
public final class StepStatusRule {

    private StepStatusRule() {
    }

    /** Chưa ghi danh là TODO; đã hoàn thành là DONE; còn lại (ENROLLED, IN_PROGRESS) là DOING. */
    public static StepStatus initialStatus(Enrollment enrollment) {
        if (enrollment == null) {
            return StepStatus.TODO;
        }
        return enrollment.getStatus() == EnrollmentStatus.COMPLETED ? StepStatus.DONE : StepStatus.DOING;
    }

    /** Thời điểm hoàn thành: lấy {@code completedAt} của ghi danh, thiếu thì dùng {@code now}. */
    public static Instant doneAt(Enrollment enrollment, Instant now) {
        return enrollment.getCompletedAt() != null ? enrollment.getCompletedAt() : now;
    }
}
