package com.rikkei.jobs.ai.repository;

import com.rikkei.jobs.ai.entity.AiUsage;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

/** Đếm lượt bằng câu SQL nguyên tử để hai lời gọi đồng thời không cùng lọt qua hạn mức. */
public interface AiUsageRepository extends JpaRepository<AiUsage, AiUsage.Key> {

    /** Dòng đầu tiên trong ngày: tạo với count = 1. Trả 0 nếu dòng đã có. */
    @Transactional
    @Modifying
    @Query(value = "INSERT INTO {h-schema}ai_usage (user_id, usage_date, count) VALUES (:userId, :date, 1) "
            + "ON CONFLICT DO NOTHING", nativeQuery = true)
    int insertFirst(@Param("userId") UUID userId, @Param("date") LocalDate date);

    /** Tăng 1 nếu còn dưới hạn mức. Trả 0 nếu đã hết lượt. */
    @Transactional
    @Modifying
    @Query(value = "UPDATE {h-schema}ai_usage SET count = count + 1 "
            + "WHERE user_id = :userId AND usage_date = :date AND count < :limit", nativeQuery = true)
    int incrementBelow(@Param("userId") UUID userId, @Param("date") LocalDate date, @Param("limit") int limit);

    @Query("select u.count from AiUsage u where u.userId = :userId and u.usageDate = :date")
    Optional<Integer> countOn(@Param("userId") UUID userId, @Param("date") LocalDate date);
}
