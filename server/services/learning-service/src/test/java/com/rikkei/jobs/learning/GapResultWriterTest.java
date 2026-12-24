package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.learning.entity.GapResult;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.repository.GapResultRepository;
import com.rikkei.jobs.learning.service.GapResultWriter;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Kiểm tra thay thế nguyên tử ảnh chụp {@link GapResult} của ứng viên theo mục tiêu.
 * Mỗi test tạo {@code userId} và {@code targetId} ngẫu nhiên, sau đó dọn theo {@code userId}.
 */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class GapResultWriterTest {

    @Autowired GapResultWriter writer;
    @Autowired GapResultRepository gapResults;

    private final List<UUID> createdUserIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        if (createdUserIds.isEmpty()) {
            return;
        }
        List<GapResult> ownRows = gapResults.findAll().stream()
                .filter(row -> createdUserIds.contains(row.getUserId()))
                .toList();
        if (!ownRows.isEmpty()) {
            gapResults.deleteAll(ownRows);
        }
        createdUserIds.clear();
    }

    @Test
    void replaceStoresAllRowsIncludingZeroGap() {
        UUID userId = newUserId();
        UUID targetId = UUID.randomUUID();
        UUID skillHighGap = UUID.randomUUID();
        UUID skillMediumGap = UUID.randomUUID();
        UUID skillZeroGap = UUID.randomUUID();
        Instant computedAt = Instant.parse("2026-12-02T10:00:00Z");

        List<GapResult> rows = List.of(
                new GapResult(
                        userId,
                        TargetType.POSITION,
                        targetId,
                        skillHighGap,
                        true,
                        60,
                        new BigDecimal("0.00"),
                        new BigDecimal("60.00"),
                        computedAt),
                new GapResult(
                        userId,
                        TargetType.POSITION,
                        targetId,
                        skillMediumGap,
                        false,
                        50,
                        new BigDecimal("29.12"),
                        new BigDecimal("20.88"),
                        computedAt),
                new GapResult(
                        userId,
                        TargetType.POSITION,
                        targetId,
                        skillZeroGap,
                        true,
                        70,
                        new BigDecimal("82.06"),
                        new BigDecimal("0.00"),
                        computedAt));

        writer.replace(userId, TargetType.POSITION, targetId, rows);

        List<GapResult> saved =
                gapResults.findByUserIdAndTargetTypeAndTargetId(userId, TargetType.POSITION, targetId);
        assertThat(saved).hasSize(3);

        Map<UUID, GapResult> bySkill =
                saved.stream().collect(Collectors.toMap(GapResult::getSkillId, Function.identity()));

        GapResult high = bySkill.get(skillHighGap);
        assertThat(high.isMandatory()).isTrue();
        assertThat(high.getRequired()).isEqualTo(60);
        assertThat(high.getCurrent()).isEqualByComparingTo("0.00");
        assertThat(high.getGap()).isEqualByComparingTo("60.00");
        assertThat(high.getComputedAt()).isEqualTo(computedAt);

        GapResult medium = bySkill.get(skillMediumGap);
        assertThat(medium.isMandatory()).isFalse();
        assertThat(medium.getRequired()).isEqualTo(50);
        assertThat(medium.getCurrent()).isEqualByComparingTo("29.12");
        assertThat(medium.getGap()).isEqualByComparingTo("20.88");
        assertThat(medium.getComputedAt()).isEqualTo(computedAt);

        GapResult zero = bySkill.get(skillZeroGap);
        assertThat(zero).isNotNull();
        assertThat(zero.isMandatory()).isTrue();
        assertThat(zero.getRequired()).isEqualTo(70);
        assertThat(zero.getCurrent()).isEqualByComparingTo("82.06");
        assertThat(zero.getGap()).isEqualByComparingTo("0.00");
        assertThat(zero.getComputedAt()).isEqualTo(computedAt);
    }

    @Test
    void replaceSecondTimeSwapsSnapshot() {
        UUID userId = newUserId();
        UUID targetId = UUID.randomUUID();
        UUID skill1 = UUID.randomUUID();
        UUID skill2 = UUID.randomUUID();
        UUID skill3 = UUID.randomUUID();
        UUID skill4 = UUID.randomUUID();
        Instant firstTime = Instant.parse("2026-12-02T10:00:00Z");
        Instant secondTime = Instant.parse("2026-12-02T11:00:00Z");

        writer.replace(
                userId,
                TargetType.JOB,
                targetId,
                List.of(
                        row(userId, TargetType.JOB, targetId, skill1, true, 70, "10.00", "60.00", firstTime),
                        row(userId, TargetType.JOB, targetId, skill2, true, 60, "40.00", "20.00", firstTime),
                        row(userId, TargetType.JOB, targetId, skill3, false, 50, "50.00", "0.00", firstTime)));

        writer.replace(
                userId,
                TargetType.JOB,
                targetId,
                List.of(
                        row(userId, TargetType.JOB, targetId, skill1, true, 70, "55.00", "15.00", secondTime),
                        row(userId, TargetType.JOB, targetId, skill4, false, 40, "10.00", "30.00", secondTime)));

        List<GapResult> saved =
                gapResults.findByUserIdAndTargetTypeAndTargetId(userId, TargetType.JOB, targetId);
        assertThat(saved).hasSize(2);
        assertThat(saved).extracting(GapResult::getSkillId).containsExactlyInAnyOrder(skill1, skill4);

        Map<UUID, GapResult> bySkill =
                saved.stream().collect(Collectors.toMap(GapResult::getSkillId, Function.identity()));
        assertThat(bySkill.get(skill1).getGap()).isEqualByComparingTo("15.00");
        assertThat(bySkill.get(skill4).getGap()).isEqualByComparingTo("30.00");
    }

    @Test
    void replaceWithSameSkillsDoesNotViolateKey() {
        UUID userId = newUserId();
        UUID targetId = UUID.randomUUID();
        UUID skill1 = UUID.randomUUID();
        UUID skill2 = UUID.randomUUID();
        Instant firstTime = Instant.parse("2026-12-02T10:00:00Z");
        Instant secondTime = Instant.parse("2026-12-02T12:30:00Z");

        writer.replace(
                userId,
                TargetType.POSITION,
                targetId,
                List.of(
                        row(userId, TargetType.POSITION, targetId, skill1, true, 60, "20.00", "40.00", firstTime),
                        row(userId, TargetType.POSITION, targetId, skill2, false, 50, "50.00", "0.00", firstTime)));

        writer.replace(
                userId,
                TargetType.POSITION,
                targetId,
                List.of(
                        row(userId, TargetType.POSITION, targetId, skill1, true, 60, "35.00", "25.00", secondTime),
                        row(userId, TargetType.POSITION, targetId, skill2, false, 50, "60.00", "0.00", secondTime)));

        List<GapResult> saved =
                gapResults.findByUserIdAndTargetTypeAndTargetId(userId, TargetType.POSITION, targetId);
        assertThat(saved).hasSize(2);
        assertThat(saved).extracting(GapResult::getComputedAt).containsOnly(secondTime);
    }

    @Test
    void replaceWithEmptyListClearsSnapshot() {
        UUID userId = newUserId();
        UUID targetId = UUID.randomUUID();
        UUID skill = UUID.randomUUID();
        Instant computedAt = Instant.parse("2026-12-02T10:00:00Z");

        gapResults.saveAndFlush(
                row(userId, TargetType.JOB, targetId, skill, true, 60, "20.00", "40.00", computedAt));

        writer.replace(userId, TargetType.JOB, targetId, List.of());

        assertThat(gapResults.findByUserIdAndTargetTypeAndTargetId(userId, TargetType.JOB, targetId))
                .isEmpty();
    }

    @Test
    void replaceLeavesOtherTargetsAndUsersUntouched() {
        UUID userId = newUserId();
        UUID otherUserId = newUserId();
        UUID targetId = UUID.randomUUID();
        UUID otherTargetId = UUID.randomUUID();

        UUID mainOldSkill = UUID.randomUUID();
        UUID mainNewSkill = UUID.randomUUID();
        UUID otherTargetSkill = UUID.randomUUID();
        UUID otherTypeSkill = UUID.randomUUID();
        UUID otherUserSkill = UUID.randomUUID();
        Instant t1 = Instant.parse("2026-12-02T10:00:00Z");
        Instant t2 = Instant.parse("2026-12-02T11:00:00Z");

        gapResults.saveAllAndFlush(
                List.of(
                        row(userId, TargetType.POSITION, targetId, mainOldSkill, true, 60, "10.00", "50.00", t1),
                        row(userId, TargetType.POSITION, otherTargetId, otherTargetSkill, true, 70, "30.00", "40.00", t1),
                        row(userId, TargetType.JOB, targetId, otherTypeSkill, false, 50, "25.00", "25.00", t1),
                        row(otherUserId, TargetType.POSITION, targetId, otherUserSkill, true, 80, "60.00", "20.00", t1)));

        writer.replace(
                userId,
                TargetType.POSITION,
                targetId,
                List.of(row(userId, TargetType.POSITION, targetId, mainNewSkill, true, 60, "45.00", "15.00", t2)));

        assertThat(gapResults.findByUserIdAndTargetTypeAndTargetId(userId, TargetType.POSITION, targetId))
                .extracting(GapResult::getSkillId)
                .containsExactly(mainNewSkill);

        assertThat(gapResults.findByUserIdAndTargetTypeAndTargetId(userId, TargetType.POSITION, otherTargetId))
                .extracting(GapResult::getSkillId)
                .containsExactly(otherTargetSkill);

        assertThat(gapResults.findByUserIdAndTargetTypeAndTargetId(userId, TargetType.JOB, targetId))
                .extracting(GapResult::getSkillId)
                .containsExactly(otherTypeSkill);

        assertThat(gapResults.findByUserIdAndTargetTypeAndTargetId(otherUserId, TargetType.POSITION, targetId))
                .extracting(GapResult::getSkillId)
                .containsExactly(otherUserSkill);
    }

    @Test
    void failedInsertRollsBackAndKeepsOldSnapshot() {
        UUID userId = newUserId();
        UUID targetId = UUID.randomUUID();
        UUID oldSkill1 = UUID.randomUUID();
        UUID oldSkill2 = UUID.randomUUID();
        UUID duplicateSkill = UUID.randomUUID();
        Instant oldTime = Instant.parse("2026-12-02T09:00:00Z");
        Instant newTime = Instant.parse("2026-12-02T10:00:00Z");

        gapResults.saveAllAndFlush(
                List.of(
                        row(userId, TargetType.JOB, targetId, oldSkill1, true, 70, "20.00", "50.00", oldTime),
                        row(userId, TargetType.JOB, targetId, oldSkill2, false, 50, "50.00", "0.00", oldTime)));

        List<GapResult> duplicateKeyRows = List.of(
                row(userId, TargetType.JOB, targetId, duplicateSkill, true, 60, "10.00", "50.00", newTime),
                row(userId, TargetType.JOB, targetId, duplicateSkill, false, 80, "30.00", "50.00", newTime));

        assertThatThrownBy(() -> writer.replace(userId, TargetType.JOB, targetId, duplicateKeyRows))
                .isInstanceOf(RuntimeException.class);

        List<GapResult> remaining =
                gapResults.findByUserIdAndTargetTypeAndTargetId(userId, TargetType.JOB, targetId);
        assertThat(remaining).hasSize(2);
        Map<UUID, GapResult> bySkill =
                remaining.stream().collect(Collectors.toMap(GapResult::getSkillId, Function.identity()));
        assertThat(bySkill).containsOnlyKeys(oldSkill1, oldSkill2);
        assertThat(bySkill.get(oldSkill1).getGap()).isEqualByComparingTo("50.00");
        assertThat(bySkill.get(oldSkill1).getComputedAt()).isEqualTo(oldTime);
        assertThat(bySkill.get(oldSkill2).getGap()).isEqualByComparingTo("0.00");
        assertThat(bySkill.get(oldSkill2).getComputedAt()).isEqualTo(oldTime);
    }

    private UUID newUserId() {
        UUID userId = UUID.randomUUID();
        createdUserIds.add(userId);
        return userId;
    }

    private static GapResult row(
            UUID userId,
            TargetType type,
            UUID targetId,
            UUID skillId,
            boolean mandatory,
            int required,
            String current,
            String gap,
            Instant computedAt) {
        return new GapResult(
                userId,
                type,
                targetId,
                skillId,
                mandatory,
                required,
                new BigDecimal(current),
                new BigDecimal(gap),
                computedAt);
    }
}
