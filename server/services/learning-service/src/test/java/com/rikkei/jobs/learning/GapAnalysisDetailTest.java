package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.learning.client.CatalogSkill;
import com.rikkei.jobs.learning.client.JobRequirement;
import com.rikkei.jobs.learning.client.ProfileSkillClient;
import com.rikkei.jobs.learning.client.SkillCatalogClient;
import com.rikkei.jobs.learning.dto.response.GapDetail;
import com.rikkei.jobs.learning.dto.response.RadarSkillResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.mapper.GapAnalysisMapper;
import com.rikkei.jobs.learning.service.GapResultWriter;
import com.rikkei.jobs.learning.service.TargetRequirementResolver;
import com.rikkei.jobs.learning.service.TargetRequirementResolver.ResolvedTarget;
import com.rikkei.jobs.learning.service.impl.GapAnalysisServiceImpl;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class GapAnalysisDetailTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID TARGET_ID = UUID.fromString("00000000-0000-0000-0004-000000000001");
    private static final UUID SKILL_JAVA = UUID.fromString("00000000-0000-0000-0001-000000000001");
    private static final UUID SKILL_SQL = UUID.fromString("00000000-0000-0000-0001-000000000003");
    private static final String AUTH = "Bearer x";

    private TargetRequirementResolver resolver;
    private ProfileSkillClient profileSkillClient;
    private SkillCatalogClient skillCatalogClient;
    private GapResultWriter writer;
    private GapAnalysisServiceImpl service;

    @BeforeEach
    void setUp() {
        resolver = mock(TargetRequirementResolver.class);
        profileSkillClient = mock(ProfileSkillClient.class);
        skillCatalogClient = mock(SkillCatalogClient.class);
        writer = mock(GapResultWriter.class);
        service = new GapAnalysisServiceImpl(
                resolver, profileSkillClient, skillCatalogClient, writer, new GapAnalysisMapper());

        when(resolver.resolve(USER, null)).thenReturn(new ResolvedTarget(
                TargetType.POSITION, TARGET_ID, "Java Backend Fresher",
                List.of(new JobRequirement(SKILL_JAVA, true, 60), new JobRequirement(SKILL_SQL, true, 60))));
        when(profileSkillClient.verifiedScores(USER, AUTH)).thenReturn(Map.of(
                SKILL_JAVA, new BigDecimal("30.00"), SKILL_SQL, new BigDecimal("80.00")));
        when(skillCatalogClient.catalog()).thenReturn(Map.of(
                SKILL_JAVA, new CatalogSkill(SKILL_JAVA, "JAVA", "Java Core"),
                SKILL_SQL, new CatalogSkill(SKILL_SQL, "SQL", "SQL")));
    }

    @Test
    void analyzeDetailedReturnsAllSkillsIncludingAchieved() {
        GapDetail detail = service.analyzeDetailed(USER, AUTH);

        assertThat(detail.analysis().items()).hasSize(1);
        assertThat(detail.radar()).hasSize(2);
        assertThat(detail.radar()).extracting(RadarSkillResponse::skill)
                .extracting(SkillRefResponse::code).containsExactlyInAnyOrder("JAVA", "SQL");
        assertThat(detail.radar()).anySatisfy(r -> {
            assertThat(r.skill().code()).isEqualTo("SQL");
            assertThat(r.required()).isEqualTo(60);
            assertThat(r.current()).isEqualByComparingTo("80.00");
        });
        assertThat(detail.catalog()).containsKeys(SKILL_JAVA, SKILL_SQL);
    }

    @Test
    void analyzeDetailedAnalysisEqualsAnalyze() {
        assertThat(service.analyzeDetailed(USER, AUTH).analysis())
                .isEqualTo(service.analyze(USER, AUTH, null));
    }

    @Test
    void analyzeDetailedWritesSnapshotOnce() {
        service.analyzeDetailed(USER, AUTH);

        verify(writer, times(1)).replace(eq(USER), eq(TargetType.POSITION), eq(TARGET_ID), any());
    }
}
