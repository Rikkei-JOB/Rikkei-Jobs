package com.rikkei.jobs.recruitment;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.recruitment.config.InviteProperties;
import com.rikkei.jobs.recruitment.entity.InvitationStatus;
import com.rikkei.jobs.recruitment.service.InvitationGate;
import com.rikkei.jobs.recruitment.service.InvitationGate.Decision;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * DN-03: quy tắc quyết định HR có được gửi lời mời hay không. Hàm thuần, không chạm DB.
 *
 * <p>Thứ tự kiểm quan trọng: lý do nói về ứng viên (NOT_ACCEPTING) phải là thứ xét sau cùng, để HR
 * không suy ra được trạng thái riêng tư của ứng viên từ một lời mời bị chặn vì lý do khác.
 */
class InvitationGateTest {

    private static final Instant NOW = Instant.parse("2026-11-28T03:00:00Z");
    private static final String OK_MESSAGE =
        "Chào bạn, mình thấy hồ sơ của bạn rất hợp với vị trí Backend Java bên mình, mong bạn xem qua.";

    private final InvitationGate gate = new InvitationGate(new InviteProperties());

    private InvitationGate.Input.InputBuilder input() {
        return InvitationGate.Input.builder()
            .matchScore(78)
            .jobPending(0)
            .candidatePending(0)
            .blocked(false)
            .pausedUntil(null)
            .allowedLevels(Set.of())
            .jobLevel("JUNIOR")
            .lastCompanyInviteAt(Optional.empty())
            .existing(Optional.empty())
            .message(OK_MESSAGE)
            .now(NOW);
    }

    @Test
    void lowMatchIsRejected() {
        assertThat(gate.check(input().matchScore(49).build())).isEqualTo(Decision.LOW_MATCH);
        assertThat(gate.check(input().matchScore(50).build())).isEqualTo(Decision.OK);
    }

    @Test
    void jobQuotaFullIsRejected() {
        assertThat(gate.check(input().jobPending(30).build())).isEqualTo(Decision.QUOTA_FULL);
        assertThat(gate.check(input().jobPending(29).build())).isEqualTo(Decision.OK);
    }

    @Test
    void blockedCompanyIsNotAccepting() {
        assertThat(gate.check(input().blocked(true).build())).isEqualTo(Decision.NOT_ACCEPTING);
    }

    @Test
    void pausedIsNotAccepting() {
        assertThat(gate.check(input().pausedUntil(NOW.plus(1, ChronoUnit.DAYS)).build()))
            .isEqualTo(Decision.NOT_ACCEPTING);
    }

    @Test
    void expiredPauseIsIgnored() {
        assertThat(gate.check(input().pausedUntil(NOW.minusSeconds(1)).build())).isEqualTo(Decision.OK);
    }

    @Test
    void levelMismatchIsNotAccepting() {
        assertThat(gate.check(input().allowedLevels(Set.of("FRESHER")).jobLevel("JUNIOR").build()))
            .isEqualTo(Decision.NOT_ACCEPTING);
    }

    @Test
    void allowedLevelMatches() {
        assertThat(gate.check(input().allowedLevels(Set.of("FRESHER", "JUNIOR")).jobLevel("JUNIOR").build()))
            .isEqualTo(Decision.OK);
    }

    @Test
    void emptyAllowedLevelsAcceptsAll() {
        assertThat(gate.check(input().allowedLevels(Set.of()).jobLevel("SENIOR").build())).isEqualTo(Decision.OK);
    }

    /** JD không ghi cấp độ thì bộ lọc cấp độ của ứng viên không có gì để so, coi như không chặn. */
    @Test
    void jobWithoutLevelIsNotBlockedByLevelFilter() {
        assertThat(gate.check(input().allowedLevels(Set.of("FRESHER")).jobLevel(null).build()))
            .isEqualTo(Decision.OK);
    }

    @Test
    void candidateInboxFullIsNotAccepting() {
        assertThat(gate.check(input().candidatePending(5).build())).isEqualTo(Decision.NOT_ACCEPTING);
        assertThat(gate.check(input().candidatePending(4).build())).isEqualTo(Decision.OK);
    }

    @Test
    void companyCooldownIsNotAccepting() {
        assertThat(gate.check(input().lastCompanyInviteAt(Optional.of(NOW.minus(29, ChronoUnit.DAYS))).build()))
            .isEqualTo(Decision.NOT_ACCEPTING);
        assertThat(gate.check(input().lastCompanyInviteAt(Optional.of(NOW.minus(30, ChronoUnit.DAYS))).build()))
            .isEqualTo(Decision.OK);
    }

    @Test
    void declinedSameJobIsPermanent() {
        assertThat(gate.check(input()
            .existing(Optional.of(InvitationStatus.DECLINED))
            .lastCompanyInviteAt(Optional.of(NOW.minus(60, ChronoUnit.DAYS)))
            .build())).isEqualTo(Decision.DUPLICATE);
    }

    @Test
    void alreadySentSameJobIsDuplicate() {
        assertThat(gate.check(input().existing(Optional.of(InvitationStatus.SENT)).build()))
            .isEqualTo(Decision.DUPLICATE);
    }

    @Test
    void alreadyAppliedSameJobIsDuplicate() {
        assertThat(gate.check(input().existing(Optional.of(InvitationStatus.APPLIED)).build()))
            .isEqualTo(Decision.DUPLICATE);
    }

    @Test
    void messageTooShortIsRejected() {
        assertThat(gate.check(input().message("a".repeat(49)).build())).isEqualTo(Decision.MESSAGE_LENGTH);
    }

    @Test
    void messageTooLongIsRejected() {
        assertThat(gate.check(input().message("a".repeat(501)).build())).isEqualTo(Decision.MESSAGE_LENGTH);
    }

    @Test
    void blankMessageIsRejected() {
        assertThat(gate.check(input().message("   ").build())).isEqualTo(Decision.MESSAGE_LENGTH);
    }

    /**
     * Review Focus 1: đếm bằng ký tự, không phải byte. Chuỗi dưới đúng 50 ký tự nhưng hơn 50 byte UTF-8,
     * đếm theo byte sẽ chặn oan một lời nhắn hợp lệ.
     */
    @Test
    void vietnameseMessageCountsCharsNotBytes() {
        String fifty = "Chào bạn, hồ sơ của bạn rất hợp với vị trí này nhé";
        assertThat(fifty.codePointCount(0, fifty.length())).isEqualTo(50);
        assertThat(fifty.getBytes(java.nio.charset.StandardCharsets.UTF_8).length).isGreaterThan(50);

        assertThat(gate.check(input().message(fifty).build())).isEqualTo(Decision.OK);
    }

    /**
     * Màn "ai mời được" hỏi riêng phía ứng viên, không có lời nhắn và không cần điểm khớp.
     * Gọi check() ở đó sẽ bị chặn nhầm ở bước kiểm độ dài lời nhắn.
     */
    @Test
    void acceptingIgnoresMessageAndMatchScore() {
        assertThat(gate.accepting(input().message(null).matchScore(0).build())).isTrue();
        assertThat(gate.accepting(input().message(null).matchScore(0).blocked(true).build())).isFalse();
    }

    /** Lý do nói về HR được nói thẳng; lý do nói về ứng viên luôn bị xét sau cùng. */
    @Test
    void candidateReasonNeverWinsOverOtherReasons() {
        var blockedAndLowMatch = input().blocked(true).matchScore(10).build();
        assertThat(gate.check(blockedAndLowMatch)).isEqualTo(Decision.LOW_MATCH);

        var blockedAndQuotaFull = input().blocked(true).jobPending(30).build();
        assertThat(gate.check(blockedAndQuotaFull)).isEqualTo(Decision.QUOTA_FULL);

        var blockedAndDuplicate = input().blocked(true).existing(Optional.of(InvitationStatus.SENT)).build();
        assertThat(gate.check(blockedAndDuplicate)).isEqualTo(Decision.DUPLICATE);
    }
}
