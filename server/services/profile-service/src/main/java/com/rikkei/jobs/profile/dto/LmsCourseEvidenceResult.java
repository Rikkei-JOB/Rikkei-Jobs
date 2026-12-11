package com.rikkei.jobs.profile.dto;

import java.math.BigDecimal;

/** Kết quả ghi bằng chứng khoá học LMS; verifiedScore có thể null khi kỹ năng chưa có điểm xác minh. */
public record LmsCourseEvidenceResult(String sourceRef, BigDecimal verifiedScore) { }
