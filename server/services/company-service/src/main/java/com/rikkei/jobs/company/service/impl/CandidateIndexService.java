package com.rikkei.jobs.company.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.company.client.PublicCandidateClient;
import com.rikkei.jobs.company.client.PublicCandidateClient.Change;
import com.rikkei.jobs.company.config.AppProperties;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.entity.JobSkill;
import com.rikkei.jobs.company.repository.CandidateIndexRepository;
import com.rikkei.jobs.company.entity.MatchScore;
import com.rikkei.jobs.company.repository.BatchMatchWriter;
import com.rikkei.jobs.company.repository.CandidateIndexRepository.SyncState;
import com.rikkei.jobs.company.util.MatchCalculator;
import com.rikkei.jobs.company.util.MatchCalculator.JobSkillInput;
import com.rikkei.jobs.company.util.MatchCalculator.MatchResult;
import com.rikkei.jobs.company.util.MatchDetail;
import com.rikkei.jobs.company.util.MatchDetail.Detail;
import com.rikkei.jobs.company.util.MatchDetail.Input;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * NT-16: giữ bản sao ứng viên công khai và bộ đệm điểm khớp (match_scores) cho màn tìm ứng viên.
 *
 * <ul>
 *   <li>Đồng bộ: hỏi profile-service "ai thay đổi từ mốc trước" (tối đa một lần mỗi {@code sync-interval}), ghi bản sao
 *       và đánh dấu stale điểm khớp của những người đó.</li>
 *   <li>Tính lại: với một JD, chỉ tính các dòng stale hoặc chưa có (JD đổi kỹ năng thì JobService đã đánh dấu stale
 *       cả JD). Tính ngay trong company-service từ bản sao, không gọi profile-service theo từng người.</li>
 * </ul>
 *
 * <p>Lời gọi HTTP không chạy trong transaction DB; mỗi lô ghi DB có transaction riêng.
 */
@Slf4j
@Service
public class CandidateIndexService {

    private final PublicCandidateClient publicCandidates;
    private final CandidateIndexRepository index;
    private final AppProperties properties;
    private final ObjectMapper objectMapper;
    private final BatchMatchWriter writer;
    private final TransactionTemplate transactions;
    private final Clock clock;
    /** Một tiến trình đồng bộ tại một thời điểm: hai lần tìm cùng lúc không cùng ghi một lô vào bản sao. */
    private final ReentrantLock syncLock = new ReentrantLock();
    /** Đồng bộ nền khi đã có bản sao; một luồng là đủ vì khoá chỉ cho một lần đồng bộ chạy. */
    private final java.util.concurrent.ExecutorService background = java.util.concurrent.Executors.newSingleThreadExecutor(
        runnable -> {
            Thread thread = new Thread(runnable, "candidate-index-sync");
            thread.setDaemon(true);
            return thread;
        });
    /**
     * Khoá theo từng JD: hai lần tính cùng một JD không ghi chồng lên nhau, còn tác vụ nền đang tính JD A thì lần tìm
     * JD B không phải chờ.
     */
    private final java.util.concurrent.ConcurrentHashMap<UUID, ReentrantLock> scoreLocks =
        new java.util.concurrent.ConcurrentHashMap<>();

    public CandidateIndexService(PublicCandidateClient publicCandidates, CandidateIndexRepository index,
                                 AppProperties properties, ObjectMapper objectMapper, TransactionTemplate transactions,
                                 Clock clock, BatchMatchWriter writer) {
        this.publicCandidates = publicCandidates;
        this.index = index;
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.transactions = transactions;
        this.clock = clock;
        this.writer = writer;
    }

    /**
     * Đưa bản sao về gần với profile-service, tối đa một lần mỗi {@code sync-interval}.
     *
     * <p>Chưa có bản sao: đồng bộ ngay và lỗi thì báo 503 (không có gì để trả). Đã có bản sao: mặc định chạy nền
     * ({@code sync-async}) để lần tìm không chờ profile-service; thay đổi của ứng viên có ở lần tìm kế tiếp. Lỗi khi đã
     * có bản sao chỉ ghi log, màn tìm vẫn chạy bằng bản đang có. Đổi kỹ năng JD không qua đây (đánh dấu stale tại chỗ).
     */
    public void sync(String authorization) {
        SyncState state = index.state().orElse(null);
        if (state != null && !due(state)) {
            return;
        }
        if (state != null && properties.getSearch().isSyncAsync()) {
            if (syncLock.tryLock()) {
                // Nhả khoá ngay: luồng nền tự lấy khoá, còn tryLock chỉ để không xếp hàng nhiều lần đồng bộ cùng lúc.
                syncLock.unlock();
                background.execute(() -> syncNow(authorization));
            }
            return;
        }
        syncNow(authorization);
    }

    private void syncNow(String authorization) {
        syncLock.lock();
        SyncState state = null;
        try {
            state = index.state().orElse(null);
            if (state != null && !due(state)) {
                return;
            }
            pull(state, authorization);
        } catch (CompanyException e) {
            if (state == null) {
                throw e;
            }
            log.warn("Không đồng bộ được ứng viên công khai, dùng bản sao hiện có: {}", e.getMessage());
        } catch (RuntimeException e) {
            if (state == null) {
                throw e;
            }
            log.warn("Lỗi khi đồng bộ ứng viên công khai, dùng bản sao hiện có", e);
        } finally {
            syncLock.unlock();
        }
    }

    private boolean due(SyncState state) {
        return !state.checkedAt().plus(properties.getSearch().getSyncInterval()).isAfter(clock.instant());
    }

    /**
     * Lấy thay đổi theo keyset (changedAt, userId). Ngoài các dòng mới hơn mốc, đọc lại một đoạn {@code sync-overlap}
     * trước lần kiểm tra trước: transaction commit muộn có thể mang thời điểm sớm hơn lúc ta đã đọc. Dòng đọc lại mà
     * bản sao đã có đúng thời điểm đó thì bỏ qua (repository.apply), nên không ghi thừa hay làm stale điểm khớp.
     */
    private void pull(SyncState state, String authorization) {
        Instant checkedAt = clock.instant();
        Instant since;
        UUID after;
        if (state == null) {
            since = Instant.EPOCH;
            after = null;
        } else {
            Instant window = state.checkedAt().minus(properties.getSearch().getSyncOverlap());
            if (window.isBefore(state.syncedUntil())) {
                since = window;
                after = null;
            } else {
                since = state.syncedUntil();
                after = state.lastUserId();
            }
        }
        Instant until = state == null ? Instant.EPOCH : state.syncedUntil();
        UUID lastUser = state == null ? new UUID(0, 0) : state.lastUserId();
        int applied = 0;
        while (true) {
            PublicCandidateClient.Changes page = publicCandidates.changes(since, after, authorization);
            List<Change> items = page.items();
            if (!items.isEmpty()) {
                Integer written = transactions.execute(tx -> index.apply(items));
                applied += written == null ? 0 : written;
                Change last = items.get(items.size() - 1);
                since = last.changedAt();
                after = last.userId();
                // Thứ tự do SQL của profile-service quyết định: dòng cuối là mốc mới nếu không lùi về trước mốc cũ.
                if (!last.changedAt().isBefore(until)) {
                    until = last.changedAt();
                    lastUser = last.userId();
                }
            }
            if (!page.hasMore() || items.isEmpty()) {
                break;
            }
        }
        Instant finalUntil = until;
        UUID finalLast = lastUser;
        transactions.executeWithoutResult(tx -> index.saveState(finalUntil, finalLast, checkedAt));
        if (applied > 0) {
            log.debug("Đồng bộ {} thay đổi ứng viên công khai", applied);
        }
    }

    /**
     * Tính lại điểm khớp của JD cho những người chưa có hoặc stale. {@code names} chỉ được gọi khi thật sự có dòng phải
     * tính (lấy tên kỹ năng tốn một lời gọi danh mục).
     */
    public int refreshScores(UUID jobId, Long jobVersion, List<JobSkill> jobSkills, Supplier<Map<UUID, String>> names) {
        // Mốc thời gian lấy trước mọi thao tác đọc, như BatchMatchService của DN-04: bản tính chậm hơn không đè bản mới hơn.
        Instant started = writer.startedAt(clock);
        List<UUID> pending = index.usersNeedingScore(jobId);
        if (pending.isEmpty()) {
            return 0;
        }
        ReentrantLock scoreLock = scoreLocks.computeIfAbsent(jobId, id -> new ReentrantLock());
        scoreLock.lock();
        try {
            pending = index.usersNeedingScore(jobId);
            if (pending.isEmpty()) {
                return 0;
            }
            Map<UUID, String> skillNames = names.get();
            List<JobSkillInput> inputs = jobSkills.stream()
                .map(s -> new JobSkillInput(s.getSkillId(), skillNames.getOrDefault(s.getSkillId(), s.getSkillId().toString()),
                    s.isRequired(), s.getMinScore()))
                .toList();
            Map<UUID, Map<UUID, BigDecimal>> scores = index.verifiedScores(pending,
                jobSkills.stream().map(JobSkill::getSkillId).distinct().toList());
            List<MatchScore> rows = new ArrayList<>(pending.size());
            for (UUID userId : pending) {
                Map<UUID, BigDecimal> verified = scores.getOrDefault(userId, Map.of());
                MatchResult result = MatchCalculator.calculate(inputs, verified);
                rows.add(new MatchScore(jobId, userId, result.score(), detail(jobSkills, verified, result), false, started));
            }
            try {
                // Ghi như DN-04: giữ dòng JD và so version (JD đổi kỹ năng giữa chừng thì 409, không ghi điểm cũ đè cờ stale),
                // chỉ ghi khi bản này mới hơn bản đang có.
                writer.save(jobId, jobVersion, rows);
            } catch (ResponseStatusException e) {
                if (e.getStatusCode() != HttpStatus.CONFLICT) {
                    throw e;
                }
                log.debug("JD {} vừa đổi trong lúc tính điểm khớp; các dòng vẫn stale và sẽ được tính lại", jobId);
                return 0;
            }
            return rows.size();
        } finally {
            scoreLock.unlock();
        }
    }

    /** Cùng định dạng DN-06 ghi, để màn chi tiết điểm khớp dùng lại được dòng này mà không tính lại. */
    private String detail(List<JobSkill> jobSkills, Map<UUID, BigDecimal> verified, MatchResult result) {
        List<Input> inputs = jobSkills.stream()
            .map(s -> new Input(s.getSkillId(), s.isRequired(), s.getMinScore(), verified.get(s.getSkillId())))
            .sorted(Comparator.comparing(Input::skillId))
            .toList();
        try {
            return objectMapper.writeValueAsString(new Detail(inputs, result.belowMinimum(),
                MatchDetail.items(result.met()), MatchDetail.items(result.missing())));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không ghi được detail của match_scores", e);
        }
    }

    /** Đọc detail đã lưu; lỗi định dạng (dòng rất cũ) thì coi như không có giải thích thay vì làm hỏng cả trang. */
    public Detail readDetail(String json) {
        try {
            return objectMapper.readValue(json, Detail.class);
        } catch (JsonProcessingException | RuntimeException e) {
            log.debug("Không đọc được detail của match_scores", e);
            return new Detail(List.of(), false, List.of(), List.of());
        }
    }
}
