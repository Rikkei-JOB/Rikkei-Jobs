package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.dto.response.GapAnalysisResponse;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.RadarSkillResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.GapResult;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.mapper.GapAnalysisMapper;
import com.rikkei.jobs.learning.util.GapItem;
import com.rikkei.jobs.learning.util.GapOutcome;
import com.rikkei.jobs.learning.util.GapPriority;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GapAnalysisMapperTest {

    private static final UUID SKILL_OOP = UUID.fromString("00000000-0000-0000-0001-000000000002");
    private static final UUID SKILL_GIT = UUID.fromString("00000000-0000-0000-0001-000000000006");
    private static final UUID SKILL_JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final UUID SKILL_SQL = UUID.fromString("00000000-0000-0000-0001-000000000003");

    private final GapAnalysisMapper mapper = new GapAnalysisMapper();

    @Test
    void toResponseKeepsOnlyMissingItemsInOrder() {
        UUID positionId = UUID.fromString("00000000-0000-0000-0004-000000000001");
        TargetResponse target = new TargetResponse(TargetType.POSITION, positionId, "Java Backend Fresher");
        GapOutcome outcome = new GapOutcome(50, List.of(
                new GapItem(SKILL_OOP, "OOP", true, 60, new BigDecimal("0.00"), new BigDecimal("60.00"), GapPriority.HIGH),
                new GapItem(SKILL_GIT, "GIT", true, 50, new BigDecimal("90.00"), new BigDecimal("0.00"), GapPriority.LOW),
                new GapItem(SKILL_JAVA, "JAVA", false, 70, new BigDecimal("49.12"), new BigDecimal("20.88"), GapPriority.MEDIUM),
                new GapItem(SKILL_SQL, "SQL", true, 60, new BigDecimal("81.15"), new BigDecimal("0.00"), GapPriority.LOW)));
        Map<UUID, CatalogSkill> catalog = Map.of(
                SKILL_OOP, new CatalogSkill(SKILL_OOP, "OOP", "Lập trình hướng đối tượng"),
                SKILL_JAVA, new CatalogSkill(SKILL_JAVA, "JAVA", "Java Core"));

        GapAnalysisResponse response = mapper.toResponse(target, outcome, catalog);

        assertThat(response.target()).isEqualTo(target);
        assertThat(response.readiness()).isEqualTo(50);
        assertThat(response.items()).containsExactly(
                new GapItemResponse(
                        new SkillRefResponse(SKILL_OOP, "OOP", "Lập trình hướng đối tượng"),
                        true,
                        60,
                        new BigDecimal("0.00"),
                        new BigDecimal("60.00"),
                        GapPriority.HIGH),
                new GapItemResponse(
                        new SkillRefResponse(SKILL_JAVA, "JAVA", "Java Core"),
                        false,
                        70,
                        new BigDecimal("49.12"),
                        new BigDecimal("20.88"),
                        GapPriority.MEDIUM));
    }

    @Test
    void toResponseWithAllAchievedHasEmptyItems() {
        UUID jobId = UUID.randomUUID();
        TargetResponse target = new TargetResponse(TargetType.JOB, jobId, "Lập trình viên Java");
        GapOutcome outcome = new GapOutcome(100, List.of(
                new GapItem(SKILL_JAVA, "JAVA", true, 60, new BigDecimal("65.00"), new BigDecimal("0.00"), GapPriority.LOW),
                new GapItem(SKILL_SQL, "SQL", true, 60, new BigDecimal("65.00"), new BigDecimal("0.00"), GapPriority.LOW)));

        GapAnalysisResponse response = mapper.toResponse(target, outcome, Map.of());

        assertThat(response.target()).isEqualTo(target);
        assertThat(response.readiness()).isEqualTo(100);
        assertThat(response.items()).isEmpty();
    }

    @Test
    void skillRefUsesCatalogNameAndCode() {
        Map<UUID, CatalogSkill> catalog = Map.of(
                SKILL_OOP, new CatalogSkill(SKILL_OOP, "OOP", "Lập trình hướng đối tượng"));

        SkillRefResponse ref = mapper.skillRef(SKILL_OOP, catalog);

        assertThat(ref).isEqualTo(new SkillRefResponse(SKILL_OOP, "OOP", "Lập trình hướng đối tượng"));
    }

    @Test
    void skillRefFallsBackToCodeWhenNameBlank() {
        Map<UUID, CatalogSkill> blankNameCatalog = Map.of(
                SKILL_OOP, new CatalogSkill(SKILL_OOP, "OOP", "   "));
        Map<UUID, CatalogSkill> nullNameCatalog = Map.of(
                SKILL_JAVA, new CatalogSkill(SKILL_JAVA, "JAVA", null));

        assertThat(mapper.skillRef(SKILL_OOP, blankNameCatalog))
                .isEqualTo(new SkillRefResponse(SKILL_OOP, "OOP", "OOP"));
        assertThat(mapper.skillRef(SKILL_JAVA, nullNameCatalog))
                .isEqualTo(new SkillRefResponse(SKILL_JAVA, "JAVA", "JAVA"));
    }

    @Test
    void skillRefFallsBackToSkillIdWhenMissingFromCatalog() {
        UUID missingSkillId = UUID.fromString("00000000-0000-0000-0001-000000000099");

        SkillRefResponse ref = mapper.skillRef(missingSkillId, Map.of());

        assertThat(ref.id()).isEqualTo(missingSkillId);
        assertThat(ref.code()).isEqualTo(missingSkillId.toString());
        assertThat(ref.name()).isEqualTo(missingSkillId.toString());
    }

    @Test
    void toRowsKeepsAllItemsIncludingAchieved() {
        UUID userId = UUID.randomUUID();
        UUID targetId = UUID.fromString("00000000-0000-0000-0004-000000000001");
        Instant computedAt = Instant.parse("2026-12-02T10:15:30Z");
        GapOutcome outcome = new GapOutcome(50, List.of(
                new GapItem(SKILL_OOP, "OOP", true, 60, new BigDecimal("0.00"), new BigDecimal("60.00"), GapPriority.HIGH),
                new GapItem(SKILL_GIT, "GIT", true, 50, new BigDecimal("90.00"), new BigDecimal("0.00"), GapPriority.LOW),
                new GapItem(SKILL_JAVA, "JAVA", false, 70, new BigDecimal("49.12"), new BigDecimal("20.88"), GapPriority.MEDIUM),
                new GapItem(SKILL_SQL, "SQL", false, 60, new BigDecimal("81.15"), new BigDecimal("0.00"), GapPriority.LOW)));

        List<GapResult> rows = mapper.toRows(userId, TargetType.POSITION, targetId, outcome, computedAt);

        assertThat(rows).hasSize(4);
        assertThat(rows).allSatisfy(row -> {
            assertThat(row.getUserId()).isEqualTo(userId);
            assertThat(row.getTargetType()).isEqualTo(TargetType.POSITION);
            assertThat(row.getTargetId()).isEqualTo(targetId);
            assertThat(row.getComputedAt()).isEqualTo(computedAt);
        });

        assertRow(rows.get(0), SKILL_OOP, true, 60, "0.00", "60.00");
        assertRow(rows.get(1), SKILL_GIT, true, 50, "90.00", "0.00");
        assertRow(rows.get(2), SKILL_JAVA, false, 70, "49.12", "20.88");
        assertRow(rows.get(3), SKILL_SQL, false, 60, "81.15", "0.00");
    }

    @Test
    void toRadarIncludesAchievedSkillsInOrder() {
        GapOutcome outcome = new GapOutcome(50, List.of(
                new GapItem(SKILL_OOP, "OOP", true, 60, new BigDecimal("0.00"), new BigDecimal("60.00"), GapPriority.HIGH),
                new GapItem(SKILL_GIT, "GIT", true, 50, new BigDecimal("90.00"), new BigDecimal("0.00"), GapPriority.LOW)));
        Map<UUID, CatalogSkill> catalog = Map.of(
                SKILL_OOP, new CatalogSkill(SKILL_OOP, "OOP", "Lập trình hướng đối tượng"));

        List<RadarSkillResponse> radar = mapper.toRadar(outcome, catalog);

        assertThat(radar).containsExactly(
                new RadarSkillResponse(
                        new SkillRefResponse(SKILL_OOP, "OOP", "Lập trình hướng đối tượng"), new BigDecimal("0.00"), 60),
                new RadarSkillResponse(
                        new SkillRefResponse(SKILL_GIT, SKILL_GIT.toString(), SKILL_GIT.toString()),
                        new BigDecimal("90.00"), 50));
    }

    private static void assertRow(
            GapResult row, UUID skillId, boolean mandatory, int required, String current, String gap) {
        assertThat(row.getSkillId()).isEqualTo(skillId);
        assertThat(row.isMandatory()).isEqualTo(mandatory);
        assertThat(row.getRequired()).isEqualTo(required);
        assertThat(row.getCurrent()).isEqualTo(new BigDecimal(current));
        assertThat(row.getGap()).isEqualTo(new BigDecimal(gap));
    }
}
