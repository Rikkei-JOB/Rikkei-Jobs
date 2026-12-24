package com.rikkei.jobs.ai.repository;

import com.rikkei.jobs.ai.entity.AiCallStatus;
import com.rikkei.jobs.ai.entity.AiFeature;
import com.rikkei.jobs.ai.entity.AiLog;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiLogRepository extends JpaRepository<AiLog, Long>, JpaSpecificationExecutor<AiLog> {

    /** Dữ liệu tối thiểu để thống kê theo ngày và theo tính năng. */
    interface UsageRow {
        Instant getCreatedAt();

        AiFeature getFeature();

        AiCallStatus getStatus();

        Integer getTokensIn();

        Integer getTokensOut();
    }

    @Query("select l.createdAt as createdAt, l.feature as feature, l.status as status, l.tokensIn as tokensIn, "
            + "l.tokensOut as tokensOut from AiLog l where l.createdAt >= :from and l.createdAt < :to")
    List<UsageRow> usageBetween(@Param("from") Instant from, @Param("to") Instant to);
}
