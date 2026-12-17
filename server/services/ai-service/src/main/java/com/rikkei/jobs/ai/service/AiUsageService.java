package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.repository.AiUsageRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** Hạn mức lượt gọi mô hình mỗi ngày (theo giờ Việt Nam) cho từng tài khoản. 1 lượt = 1 lần gọi mô hình. */
@Service
@RequiredArgsConstructor
public class AiUsageService {

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private final AiUsageRepository repository;
    private final Clock clock;

    /** Giữ một lượt nếu còn; false khi đã dùng đủ {@code limit} lượt hôm nay. */
    public boolean tryConsume(UUID userId, int limit) {
        if (limit < 1) {
            return false;
        }
        LocalDate today = today();
        return repository.insertFirst(userId, today) == 1 || repository.incrementBelow(userId, today, limit) == 1;
    }

    public int usedToday(UUID userId) {
        return repository.countOn(userId, today()).orElse(0);
    }

    /** 0 giờ ngày mai (giờ Việt Nam): lúc có lượt mới. */
    public Instant resetAt() {
        return today().plusDays(1).atStartOfDay(ZONE).toInstant();
    }

    public LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }
}
