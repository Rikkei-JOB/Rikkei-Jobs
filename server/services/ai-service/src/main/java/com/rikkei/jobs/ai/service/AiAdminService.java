package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.common.pagination.PageBounds;

import com.rikkei.jobs.ai.config.AiProperties;
import com.rikkei.jobs.ai.config.AiProvider;
import com.rikkei.jobs.ai.dto.response.AiConfigResponse;
import com.rikkei.jobs.ai.dto.response.AiConfigResponse.ProviderOption;
import com.rikkei.jobs.ai.dto.response.AiLogResponse;
import com.rikkei.jobs.ai.dto.response.AiStatusResponse;
import com.rikkei.jobs.ai.dto.response.AiUsageSummaryResponse;
import com.rikkei.jobs.ai.dto.response.AiUsageSummaryResponse.DayUsage;
import com.rikkei.jobs.ai.dto.response.AiUsageSummaryResponse.FeatureUsage;
import com.rikkei.jobs.ai.dto.response.AiUsageSummaryResponse.Usage;
import com.rikkei.jobs.ai.entity.AiCallStatus;
import com.rikkei.jobs.ai.entity.AiConfig;
import com.rikkei.jobs.ai.entity.AiFeature;
import com.rikkei.jobs.ai.entity.AiLog;
import com.rikkei.jobs.ai.exception.AiBlockedException;
import com.rikkei.jobs.ai.repository.AiLogRepository;
import com.rikkei.jobs.ai.repository.AiLogRepository.UsageRow;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.dto.response.PageResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;

/** Màn quản trị AI-05: cấu hình, nhật ký, thống kê; và trạng thái AI cho người dùng thường. */
@Service
@RequiredArgsConstructor
public class AiAdminService {

    static final int MAX_PAGE_SIZE = 100;
    static final int MAX_SUMMARY_DAYS = 92;
    static final int DEFAULT_SUMMARY_DAYS = 14;

    private final AiConfigService configService;
    private final AiUsageService usageService;
    private final AiLogRepository logs;
    private final AiProperties props;

    public AiConfigResponse config() {
        return toResponse(configService.current());
    }

    public AiConfigResponse toResponse(AiConfig c) {
        List<ProviderOption> providers = Arrays.stream(AiProvider.values())
                .map(p -> new ProviderOption(p, p.defaultModel(), p == AiProvider.MOCK || props.apiKeyFor(p) != null))
                .toList();
        return new AiConfigResponse(c.getProvider(), c.getModel(), c.getTemperature(), c.getMaxTokens(),
                c.getDailyLimitPerUser(), c.isEnabled(), c.getUpdatedBy(), c.getUpdatedAt(), providers);
    }

    public AiStatusResponse status(UUID userId) {
        AiConfig c = configService.current();
        int used = usageService.usedToday(userId);
        int limit = c.getDailyLimitPerUser();
        return new AiStatusResponse(c.isEnabled(), c.isEnabled() ? null : AiBlockedException.DISABLED_MESSAGE, limit,
                used, Math.max(0, limit - used), usageService.resetAt());
    }

    /** from/to tính theo ngày giờ Việt Nam, gồm cả hai đầu. Mới nhất trước. */
    public PageResponse<AiLogResponse> logs(AiFeature feature, UUID userId, AiCallStatus status, LocalDate from,
            LocalDate to, int page, int size) {
        if (page < 1 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new BadRequestException("page phải từ 1, size từ 1 đến " + MAX_PAGE_SIZE + ".");
        }
        if (from != null && to != null && to.isBefore(from)) {
            throw new BadRequestException("to phải sau hoặc bằng from.");
        }
        Specification<AiLog> spec = (root, query, cb) -> cb.conjunction();
        if (feature != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("feature"), feature));
        }
        if (userId != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("userId"), userId));
        }
        if (status != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        if (from != null) {
            Instant start = startOf(from);
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), start));
        }
        if (to != null) {
            Instant end = startOf(to.plusDays(1));
            spec = spec.and((root, query, cb) -> cb.lessThan(root.get("createdAt"), end));
        }
        Page<AiLog> result = logs.findAll(spec,
                PageRequest.of(PageBounds.index(page, size), size, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return PageResponse.of(result, result.getContent().stream().map(AiLogResponse::of).toList());
    }

    /** Mặc định 14 ngày gần nhất; tối đa {@value #MAX_SUMMARY_DAYS} ngày. */
    public AiUsageSummaryResponse summary(LocalDate from, LocalDate to) {
        LocalDate end = to != null ? to : usageService.today();
        LocalDate start = from != null ? from : end.minusDays(DEFAULT_SUMMARY_DAYS - 1L);
        if (end.isBefore(start)) {
            throw new BadRequestException("to phải sau hoặc bằng from.");
        }
        if (ChronoUnit.DAYS.between(start, end) >= MAX_SUMMARY_DAYS) {
            throw new BadRequestException("Chỉ thống kê tối đa " + MAX_SUMMARY_DAYS + " ngày.");
        }
        Map<LocalDate, Counter> days = new TreeMap<>();
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
            days.put(d, new Counter());
        }
        Map<AiFeature, Counter> features = new EnumMap<>(AiFeature.class);
        Counter total = new Counter();
        // shortcut: gộp trong Java (đủ cho vài chục nghìn dòng/tháng); dữ liệu lớn hơn thì chuyển sang GROUP BY trong SQL.
        for (UsageRow row : logs.usageBetween(startOf(start), startOf(end.plusDays(1)))) {
            LocalDate day = row.getCreatedAt().atZone(AiUsageService.ZONE).toLocalDate();
            days.get(day).add(row);
            features.computeIfAbsent(row.getFeature(), f -> new Counter()).add(row);
            total.add(row);
        }
        List<DayUsage> byDay = new ArrayList<>();
        days.forEach((d, c) -> byDay.add(new DayUsage(d, c.total, c.ok, c.error, c.blocked, c.tokensIn, c.tokensOut)));
        List<FeatureUsage> byFeature = new ArrayList<>();
        features.forEach((f, c) -> byFeature.add(
                new FeatureUsage(f, c.total, c.ok, c.error, c.blocked, c.tokensIn, c.tokensOut)));
        return new AiUsageSummaryResponse(start, end,
                new Usage(total.total, total.ok, total.error, total.blocked, total.tokensIn, total.tokensOut),
                byDay, byFeature);
    }

    private static Instant startOf(LocalDate day) {
        return day.atStartOfDay(AiUsageService.ZONE).toInstant();
    }

    private static final class Counter {
        long total;
        long ok;
        long error;
        long blocked;
        long tokensIn;
        long tokensOut;

        void add(UsageRow row) {
            total++;
            if (row.getStatus() == AiCallStatus.OK) {
                ok++;
            } else if (row.getStatus() == AiCallStatus.ERROR) {
                error++;
            } else {
                blocked++;
            }
            tokensIn += row.getTokensIn() == null ? 0 : row.getTokensIn();
            tokensOut += row.getTokensOut() == null ? 0 : row.getTokensOut();
        }
    }
}
