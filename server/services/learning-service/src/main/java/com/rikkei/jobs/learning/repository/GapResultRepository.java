package com.rikkei.jobs.learning.repository;

import com.rikkei.jobs.learning.entity.GapResult;
import com.rikkei.jobs.learning.entity.GapResultId;
import com.rikkei.jobs.learning.entity.TargetType;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GapResultRepository extends JpaRepository<GapResult, GapResultId> {

    /** Xoá toàn bộ ảnh chụp kết quả cũ của ứng viên cho mục tiêu chỉ định trước khi chèn bản mới. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from GapResult g where g.userId = :userId and g.targetType = :type and g.targetId = :targetId")
    void deleteByTarget(
            @Param("userId") UUID userId,
            @Param("type") TargetType type,
            @Param("targetId") UUID targetId);

    List<GapResult> findByUserIdAndTargetTypeAndTargetId(
            UUID userId, TargetType targetType, UUID targetId);
}
