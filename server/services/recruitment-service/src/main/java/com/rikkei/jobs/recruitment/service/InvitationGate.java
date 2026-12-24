package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.recruitment.config.InviteProperties;
import com.rikkei.jobs.recruitment.entity.InvitationStatus;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * DN-03: quyết định một lời mời có được gửi hay không. Hàm thuần — mọi số liệu đã được đếm sẵn ở tầng service.
 *
 * <p><b>Thứ tự kiểm là một phần của hợp đồng bảo mật.</b> Hai lý do đầu nói về chính request, hai lý do giữa
 * nói về HR, lý do cuối nói về ứng viên. Nhờ xét {@code NOT_ACCEPTING} sau cùng, HR không bao giờ suy ra được
 * ứng viên đã chặn mình, đang tạm nghỉ, hay đã đầy hộp lời mời — họ chỉ thấy một câu trung tính.
 */
@Component
@RequiredArgsConstructor
public class InvitationGate {

    private final InviteProperties properties;

    public enum Decision { OK, DUPLICATE, MESSAGE_LENGTH, LOW_MATCH, QUOTA_FULL, NOT_ACCEPTING }

    @Builder
    public record Input(int matchScore, long jobPending, long candidatePending, boolean blocked,
                        Instant pausedUntil, Set<String> allowedLevels, String jobLevel,
                        Optional<Instant> lastCompanyInviteAt, Optional<InvitationStatus> existing,
                        String message, Instant now) {}

    public Decision check(Input input) {
        // Đã có lời mời cho đúng JD này: một cặp (JD, ứng viên) chỉ có một lời mời, vĩnh viễn.
        // Từ chối ở một JD là từ chối hẳn JD đó, không có chuyện mời lại sau 30 ngày.
        if (input.existing().isPresent()) {
            return Decision.DUPLICATE;
        }
        if (!messageLengthOk(input.message())) {
            return Decision.MESSAGE_LENGTH;
        }
        if (input.matchScore() < properties.getMinMatchScore()) {
            return Decision.LOW_MATCH;
        }
        if (input.jobPending() >= properties.getPerJobQuota()) {
            return Decision.QUOTA_FULL;
        }
        if (!accepting(input)) {
            return Decision.NOT_ACCEPTING;
        }
        return Decision.OK;
    }

    /**
     * Chỉ các quy tắc thuộc về ứng viên, dùng cho màn "ai mời được" của HR.
     *
     * <p>Tách riêng vì câu hỏi đó không liên quan gì tới lời nhắn hay điểm khớp — hai thứ company-service
     * tự biết. Gọi {@link #check} với lời nhắn rỗng sẽ bị chặn nhầm ở bước kiểm độ dài.
     */
    public boolean accepting(Input input) {
        return !candidateDeclines(input);
    }

    /** Đếm theo code point: "Chào bạn…" 50 ký tự tiếng Việt là hơn 50 byte UTF-8. */
    private boolean messageLengthOk(String message) {
        if (message == null || message.isBlank()) {
            return false;
        }
        int length = message.codePointCount(0, message.length());
        return length >= properties.getMessageMin() && length <= properties.getMessageMax();
    }

    /** Gộp mọi lý do thuộc về ứng viên vào một chỗ: ra ngoài chúng không phân biệt được với nhau. */
    private boolean candidateDeclines(Input input) {
        if (input.blocked()) {
            return true;
        }
        if (input.pausedUntil() != null && input.pausedUntil().isAfter(input.now())) {
            return true;
        }
        // JD không ghi cấp độ thì bộ lọc cấp độ không có gì để so, coi như không chặn.
        if (!input.allowedLevels().isEmpty() && input.jobLevel() != null
            && !input.allowedLevels().contains(input.jobLevel())) {
            return true;
        }
        if (input.candidatePending() >= properties.getMaxPendingPerCandidate()) {
            return true;
        }
        return input.lastCompanyInviteAt()
            .map(last -> ChronoUnit.DAYS.between(last, input.now()) < properties.getCompanyCooldownDays())
            .orElse(false);
    }
}
