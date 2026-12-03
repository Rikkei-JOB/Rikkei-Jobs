package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.ProfileSkillClient;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.mapper.GapAnalysisMapper;
import com.rikkei.jobs.learning.service.GapAnalysisService;
import com.rikkei.jobs.learning.service.GapResultWriter;
import com.rikkei.jobs.learning.service.TargetRequirementResolver;
import com.rikkei.jobs.learning.service.TargetRequirementResolver.ResolvedTarget;
import com.rikkei.jobs.learning.util.GapCalculator;
import com.rikkei.jobs.learning.util.GapOutcome;
import com.rikkei.jobs.learning.util.GapRequirement;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Triển khai phân tích khoảng thiếu. Cố ý KHÔNG dùng {@code @Transactional}: các lời gọi HTTP ra ngoài phải xong hết
 * trước khi ghi snapshot, nên lỗi dịch vụ ngoài không bao giờ làm đổi snapshot cũ.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GapAnalysisServiceImpl implements GapAnalysisService {

    private final TargetRequirementResolver resolver;
    private final ProfileSkillClient profileSkillClient;
    private final SkillCatalogClient skillCatalogClient;
    private final GapResultWriter writer;
    private final GapAnalysisMapper mapper;

    @Override
    public GapAnalysisResponse analyze(UUID userId, String authorization, UUID previewJobId) {
        ResolvedTarget target = resolver.resolve(userId, previewJobId);
        Map<UUID, BigDecimal> verifiedScores = profileSkillClient.verifiedScores(userId, authorization);
        Map<UUID, CatalogSkill> catalog = skillCatalogClient.catalog();

        List<GapRequirement> requirements = target.requirements().stream()
                .map(r -> new GapRequirement(
                        r.skillId(), mapper.skillRef(r.skillId(), catalog).code(), r.mandatory(), r.required()))
                .toList();
        GapOutcome outcome = GapCalculator.calculate(requirements, verifiedScores);

        try {
            writer.replace(userId, target.type(), target.id(),
                    mapper.toRows(userId, target.type(), target.id(), outcome, Instant.now()));
        } catch (DataIntegrityViolationException | ConcurrencyFailureException ex) {
            // Hai yêu cầu đồng thời ghi cùng khoá (trùng khoá) hoặc tranh khoá/deadlock: bỏ qua,
            // bản của yêu cầu kia đã hoặc đang được lưu; snapshot là phụ, kết quả phân tích vẫn trả về.
            log.warn("Bỏ qua lỗi ghi đồng thời snapshot khoảng thiếu của user {}", userId, ex);
        }

        return mapper.toResponse(new TargetResponse(target.type(), target.id(), target.name()), outcome, catalog);
    }
}
