package com.rikkei.jobs.assessment.service;

import com.rikkei.jobs.assessment.client.EvaluationIdentityClient;
import com.rikkei.jobs.assessment.client.PmEvaluationAssignmentClient;
import com.rikkei.jobs.assessment.config.EvaluationLinkException;
import com.rikkei.jobs.assessment.dto.request.CreateEvaluationRequest;
import com.rikkei.jobs.assessment.dto.response.EvaluationResponse;
import com.rikkei.jobs.assessment.entity.EvaluationContext;
import com.rikkei.jobs.assessment.entity.EvaluationStatus;
import com.rikkei.jobs.assessment.repository.EvaluationBatchRepository;
import com.rikkei.jobs.assessment.repository.EvaluationLinkRepository;
import com.rikkei.jobs.assessment.repository.EvaluationRepository;
import com.rikkei.jobs.assessment.repository.EvaluationTemplateRepository;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EvaluationLinkService {
    private static final Duration LINK_TTL = Duration.ofDays(7);
    private static final Pattern TOKEN_PATTERN = Pattern.compile("[A-Za-z0-9_-]{43}");
    private final SecureRandom random = new SecureRandom();

    private final EvaluationBatchRepository batches;
    private final EvaluationLinkRepository links;
    private final EvaluationRepository evaluations;
    private final EvaluationTemplateRepository templates;
    private final EvaluationService evaluation;
    private final PmEvaluationAssignmentClient pm;
    private final EvaluationIdentityClient identity;
    private final String webBaseUrl;

    public EvaluationLinkService(EvaluationBatchRepository batches, EvaluationLinkRepository links,
            EvaluationRepository evaluations, EvaluationTemplateRepository templates, EvaluationService evaluation,
            PmEvaluationAssignmentClient pm, EvaluationIdentityClient identity,
            @Value("${app.evaluation.web-base-url:${WEB_BASE_URL:http://localhost:3000}}") String webBaseUrl) {
        this.batches = batches;
        this.links = links;
        this.evaluations = evaluations;
        this.templates = templates;
        this.evaluation = evaluation;
        this.pm = pm;
        this.identity = identity;
        URI base = URI.create(webBaseUrl);
        if (base.getHost() == null || !("http".equals(base.getScheme()) || "https".equals(base.getScheme()))
                || base.getQuery() != null || base.getFragment() != null || base.getUserInfo() != null) {
            throw new IllegalArgumentException("WEB_BASE_URL phải là địa chỉ HTTP(S) của frontend");
        }
        this.webBaseUrl = webBaseUrl.endsWith("/") ? webBaseUrl.substring(0, webBaseUrl.length() - 1) : webBaseUrl;
    }

    public record IssuedLink(String url) {}
    public record RedeemedLink(UUID evaluationId, EvaluationStatus status, String accessToken, Instant expiresAt,
                               String candidateName, String batchCode) {}

    @Transactional
    public IssuedLink issue(String mentorEmail, String lmsUserId, String pmBatchId) {
        String email = mentorEmail.trim().toLowerCase(Locale.ROOT);
        if (!pm.matches(lmsUserId, pmBatchId, email)) {
            throw new EvaluationLinkException(HttpStatus.FORBIDDEN, "EVALUATION_ASSIGNMENT_MISMATCH",
                    "Mentor không được phân công cho thực tập sinh trong đợt này");
        }
        UUID userId = identity.candidateId(lmsUserId);
        var batch = batches.lockForPmCode(pmBatchId).orElseThrow(() ->
                new EvaluationLinkException(HttpStatus.CONFLICT, "EVALUATION_BATCH_UNMAPPED",
                        "Đợt thực tập chưa có ánh xạ đánh giá"));
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = Instant.now();
        links.replace(UUID.randomUUID(), hash(token), email, userId, batch.id(), now, now.plus(LINK_TTL));
        return new IssuedLink(webBaseUrl + "/evaluate/" + token);
    }

    @Transactional
    public RedeemedLink redeem(String token, AuthPrincipal currentAccount) {
        if (!TOKEN_PATTERN.matcher(token).matches()) {
            throw invalidLink();
        }
        String tokenHash = hash(token);
        var initial = links.findByHash(tokenHash).orElseThrow(EvaluationLinkService::invalidLink);
        ensureActive(initial);
        // The same batch row serializes issuance and draft creation before any link row is written.
        var batch = batches.lockForId(initial.batchId()).orElseThrow(EvaluationLinkService::invalidLink);
        var link = links.findByHash(tokenHash).orElseThrow(EvaluationLinkService::invalidLink);
        ensureActive(link);

        UUID mentorId = identity.mentorId(link.mentorEmail());
        if (currentAccount != null && !mentorId.equals(currentAccount.getUserId())) {
            throw new EvaluationLinkException(HttpStatus.CONFLICT, "EVALUATION_ACCOUNT_MISMATCH",
                    "Trình duyệt đang đăng nhập bằng tài khoản khác");
        }
        var principal = new AuthPrincipal(mentorId, Role.MENTOR, null);
        EvaluationResponse form = evaluations.findByUserIdAndInternshipBatchKeyAndMentorId(
                link.userId(), batch.id(), mentorId)
                .map(existing -> evaluation.get(existing.getId(), principal))
                .orElseGet(() -> createDraft(link, batch, principal));
        String candidateName = identity.candidateName(link.userId());
        var session = identity.session(mentorId, form.getId(), link.id(), link.expiresAt());
        ensureActive(link);
        links.markUsed(link.id(), form.getId(), Instant.now());
        return new RedeemedLink(form.getId(), form.getStatus(), session.accessToken(), session.expiresAt(),
                candidateName, batch.pmCode());
    }

    private EvaluationResponse createDraft(EvaluationLinkRepository.Link link, EvaluationBatchRepository.Batch batch,
            AuthPrincipal principal) {
        if (batch.templateId() == null || templates.findById(batch.templateId())
                .filter(template -> template.isActive() && template.getContext() == EvaluationContext.INTERNSHIP).isEmpty()) {
            throw new EvaluationLinkException(HttpStatus.CONFLICT, "EVALUATION_TEMPLATE_UNCONFIGURED",
                    "Đợt thực tập chưa có mẫu phiếu đánh giá đang hoạt động");
        }
        return evaluation.create(new CreateEvaluationRequest(batch.templateId(), link.userId(),
                EvaluationContext.INTERNSHIP, batch.id(), null, null, null), principal);
    }

    private static void ensureActive(EvaluationLinkRepository.Link link) {
        if (link.revoked() || !link.expiresAt().isAfter(Instant.now())) {
            throw new EvaluationLinkException(HttpStatus.GONE, "EVALUATION_LINK_EXPIRED",
                    "Liên kết đánh giá đã hết hạn hoặc đã được thay thế");
        }
    }

    private static EvaluationLinkException invalidLink() {
        return new EvaluationLinkException(HttpStatus.NOT_FOUND, "EVALUATION_LINK_INVALID",
                "Liên kết đánh giá không hợp lệ");
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
