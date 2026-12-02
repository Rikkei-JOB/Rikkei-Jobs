package com.rikkei.jobs.learning.service;

import com.rikkei.jobs.learning.entity.GapResult;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.repository.GapResultRepository;
import jakarta.persistence.EntityManager;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Thay thế nguyên tử ảnh chụp kết quả phân tích khoảng thiếu kỹ năng của ứng viên cho một mục tiêu.
 *
 * <p>Phương thức {@link #replace(UUID, TargetType, UUID, List)} phải được gọi từ một bean khác để
 * proxy {@code @Transactional} của Spring có tác dụng, và nơi gọi phải đã có đủ dữ liệu từ các
 * service ngoài trước khi gọi vào đây (không gọi HTTP trong transaction DB).
 */
@Component
@RequiredArgsConstructor
public class GapResultWriter {

    private final GapResultRepository gapResults;
    private final EntityManager entityManager;

    /**
     * Xoá toàn bộ ảnh chụp cũ của {@code (userId, type, targetId)} rồi chèn danh sách mới trong cùng
     * một transaction; nếu {@code rows} rỗng thì chỉ xoá.
     *
     * <p>Cần gọi phương thức này từ một bean khác để proxy {@code @Transactional} có tác dụng, và
     * nơi gọi phải đã có đủ dữ liệu từ các service ngoài trước khi gọi.
     */
    @Transactional
    public void replace(UUID userId, TargetType type, UUID targetId, List<GapResult> rows) {
        gapResults.deleteByTarget(userId, type, targetId);
        if (rows.isEmpty()) {
            return;
        }
        // GapResult dùng @IdClass không cài Persistable nên saveAll đơn thuần sẽ gọi merge và gộp âm thầm
        // các dòng trùng khoá; persist trước để ép INSERT mới và để JPA báo lỗi ngay khi trùng khoá chính.
        for (GapResult row : rows) {
            GapResult toPersist = entityManager.contains(row) ? copyOf(row) : row;
            entityManager.persist(toPersist);
        }
        gapResults.saveAll(rows);
        entityManager.flush();
    }

    private static GapResult copyOf(GapResult row) {
        return new GapResult(
                row.getUserId(),
                row.getTargetType(),
                row.getTargetId(),
                row.getSkillId(),
                row.isMandatory(),
                row.getRequired(),
                row.getCurrent(),
                row.getGap(),
                row.getComputedAt());
    }
}
