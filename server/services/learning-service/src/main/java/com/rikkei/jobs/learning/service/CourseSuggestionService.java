package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.dto.response.CourseSuggestionResponse;
import java.util.UUID;

/** Gợi ý khoá học LMS cho các kỹ năng còn thiếu của mục tiêu đã lưu, theo bậc hiện tại của ứng viên. */
public interface CourseSuggestionService {

    /**
     * Với mỗi kỹ năng thiếu (theo phân tích khoảng thiếu), trả các khoá phù hợp bậc hiện tại,
     * kèm trạng thái ghi danh của chính người gọi nếu đã ghi danh.
     *
     * @param userId        id người gọi
     * @param authorization giá trị header {@code Authorization} để chuyển tiếp khi phân tích khoảng thiếu
     * @return gợi ý theo đúng thứ tự các kỹ năng thiếu của phân tích khoảng thiếu
     */
    CourseSuggestionResponse suggestions(UUID userId, String authorization);
}
