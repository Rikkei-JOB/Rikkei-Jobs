package com.rikkei.jobs.company.dto.response;

import java.util.List;

/**
 * {@code truncated}: tập ứng viên công khai lớn hơn trần tính điểm, giao diện nhắc HR thu hẹp bộ lọc.
 * {@code noSkills}: JD chưa có kỹ năng nào nên mọi điểm đều bằng 0 và trang sẽ vô nghĩa.
 */
public record CandidateSearchResponse(List<CandidateCardResponse> items, long total, int page, int size,
                                      boolean truncated, boolean noSkills) {}
