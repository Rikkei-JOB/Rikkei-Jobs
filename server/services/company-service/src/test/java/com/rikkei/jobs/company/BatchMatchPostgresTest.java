package com.rikkei.jobs.company;

import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import com.rikkei.jobs.company.entity.*;
import com.rikkei.jobs.common.config.security.principle.Role;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.math.BigDecimal;
import java.util.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@Testcontainers
class BatchMatchPostgresTest extends CompanyApiTestSupport {
    @org.springframework.boot.test.context.TestConfiguration
    static class FixedClock {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        java.time.Clock fixedClock() {
            return java.time.Clock.fixed(java.time.Instant.parse("2026-12-01T08:00:00Z"), java.time.ZoneOffset.UTC);
        }
    }

    @Container static PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:16-alpine");
    @DynamicPropertySource static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", db::getJdbcUrl);
        r.add("spring.datasource.username", db::getUsername);
        r.add("spring.datasource.password", db::getPassword);
    }
    @Autowired JdbcTemplate jdbc;
    @Test void batchRefreshStoresFullDetailAndCachedReadsPreserveZeroStaleAndMisses() throws Exception {
        var company = saveCompany("0101234321",CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(),JobStatus.APPROVED);
        UUID a=UUID.randomUUID(), b=UUID.randomUUID(), missing=UUID.randomUUID(), skill=UUID.randomUUID();
        jobSkills.save(new JobSkill(job.getId(),skill,true,60));
        when(applications.members(eq(job.getId()),anyList(),anyString())).thenReturn(Set.of(a,b,missing));
        when(profilesBatch(a,b)).thenReturn(Map.of(a,Map.of(skill,new BigDecimal("90"))));
        when(skillCatalog.skills(anyString())).thenReturn(List.of(new com.rikkei.jobs.company.client.CatalogSkill(skill,"JAVA","Java")));
        String body = "{\"userIds\":[\""+a+"\",\""+b+"\"]}";
        mvc.perform(post("/internal/jobs/{id}/match-scores/refresh",job.getId())
            .header("X-Internal-Key","dev-internal-key").header("Authorization","Bearer "+token(Role.STAFF))
            .contentType("application/json").content(body)).andExpect(status().isOk())
            .andExpect(jsonPath("$.items.length()").value(2));
        assertThat(matchScores.findAll()).hasSize(2);
        var zero=matchScores.findAll().stream().filter(row->row.getUserId().equals(b)).findFirst().orElseThrow();
        assertThat(zero.getScore()).isZero();
        assertThat(zero.getDetail()).contains("inputs","belowMinimum","missing","candidateScore");
        jdbc.update("update company.match_scores set stale=true where user_id=?",b);
        mvc.perform(post("/internal/jobs/{id}/match-scores",job.getId())
            .header("X-Internal-Key","dev-internal-key").header("Authorization","Bearer "+token(Role.STAFF))
            .contentType("application/json").content("{\"userIds\":[\""+b+"\",\""+missing+"\"]}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1))
            .andExpect(jsonPath("$.items[0].score").value(0)).andExpect(jsonPath("$.items[0].stale").value(true));
        verify(profileSkills,times(1)).verifiedScoresBatch(anyList(),anyString());
        verify(profileSkills,never()).verifiedScores(any(),anyString());
        verify(applications,never()).hasApplied(any(),any(),anyString());
        verify(skillCatalog,times(1)).skills(anyString());
    }

    @Autowired com.rikkei.jobs.company.repository.BatchMatchWriter writer;
    @Test void writerRejectsChangedJobAndNeverOverwritesNewerCache() {
        var company=saveCompany("0101234322",CompanyStatus.ACTIVE);
        var job=saveJob(company.getId(),JobStatus.APPROVED);
        UUID user=UUID.randomUUID();
        var newer=java.time.Instant.parse("2026-12-01T11:00:00Z");
        writer.save(job.getId(),job.getVersion(),List.of(new MatchScore(job.getId(),user,80,"{}",false,newer)));
        writer.save(job.getId(),job.getVersion(),List.of(new MatchScore(job.getId(),user,20,"{}",false,newer.minusSeconds(10))));
        assertThat(matchScores.findAll().getFirst().getScore()).isEqualTo(80);
        jdbc.update("update company.jobs set version=version+1 where id=?",job.getId());
        assertThatThrownBy(()->writer.save(job.getId(),job.getVersion(),List.of(
            new MatchScore(job.getId(),user,100,"{}",false,newer.plusSeconds(10)))))
            .isInstanceOf(org.springframework.web.server.ResponseStatusException.class);
        assertThat(matchScores.findAll().getFirst().getScore()).isEqualTo(80);
    }
    @Test void failedProfileCallRetainsOldCacheAndTamperedMemberIsRejected() throws Exception {
        var company=saveCompany("0101234323",CompanyStatus.ACTIVE);
        var job=saveJob(company.getId(),JobStatus.APPROVED);
        UUID user=UUID.randomUUID();
        matchScores.save(new MatchScore(job.getId(),user,37,"{}",true,java.time.Instant.now().minusSeconds(10)));
        when(applications.members(eq(job.getId()),anyList(),anyString())).thenReturn(Set.of(user));
        when(profileSkills.verifiedScoresBatch(anyList(),anyString())).thenThrow(new com.rikkei.jobs.company.config.exception.CompanyException(
            com.rikkei.jobs.company.config.exception.CompanyErrorCode.EXTERNAL_UNAVAILABLE,"Unavailable"));
        String body="{\"userIds\":[\""+user+"\"]}";
        mvc.perform(post("/internal/jobs/{id}/match-scores/refresh",job.getId())
            .header("X-Internal-Key","dev-internal-key").header("Authorization","Bearer "+token(Role.STAFF))
            .contentType("application/json").content(body)).andExpect(status().isServiceUnavailable());
        assertThat(matchScores.findAll().getFirst().getScore()).isEqualTo(37);
        assertThat(matchScores.findAll().getFirst().isStale()).isTrue();
        when(applications.members(eq(job.getId()),anyList(),anyString())).thenReturn(Set.of());
        mvc.perform(post("/internal/jobs/{id}/match-scores/refresh",job.getId())
            .header("X-Internal-Key","dev-internal-key").header("Authorization","Bearer "+token(Role.STAFF))
            .contentType("application/json").content(body)).andExpect(status().isNotFound());
    }
    @Autowired com.rikkei.jobs.company.service.MatchService single;
    @Autowired com.rikkei.jobs.company.service.impl.BatchMatchService batch;

    @Test void oldSingleLookupCannotOverwriteNewBulkProfileResult() {
        var company = saveCompany("0101234324", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        UUID user = UUID.randomUUID(), skill = UUID.randomUUID();
        jobSkills.save(new JobSkill(job.getId(), skill, true, 60));
        var staff = new com.rikkei.jobs.common.config.security.principle.AuthPrincipal(UUID.randomUUID(), Role.STAFF, null);
        when(applications.members(eq(job.getId()), anyList(), anyString())).thenReturn(Set.of(user));
        when(profileSkills.verifiedScoresBatch(anyList(), anyString())).thenReturn(Map.of(user, Map.of(skill, new BigDecimal("90"))));
        when(profileSkills.verifiedScores(eq(user), anyString())).thenAnswer(call -> {
            batch.refresh(job.getId(), List.of(user), staff, "Bearer x");
            return Map.of(skill, new BigDecimal("30"));
        });
        assertThat(single.forViewer(job.getId(), user, staff, "Bearer x").score()).isEqualTo(50);
        var cached = matchScores.findById(new MatchScoreId(job.getId(), user)).orElseThrow();
        assertThat(cached.getScore()).isEqualTo(100);
        assertThat(cached.isStale()).isFalse();
    }

    @Test void singleLookupStartedBeforeJobEditLeavesInvalidationIntact() {
        var company = saveCompany("0101234325", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        UUID user = UUID.randomUUID(), skill = UUID.randomUUID();
        jobSkills.save(new JobSkill(job.getId(), skill, true, 60));
        matchScores.save(new MatchScore(job.getId(), user, 80, "{}", true, java.time.Instant.EPOCH));
        when(profileSkills.verifiedScores(eq(user), anyString())).thenAnswer(call -> {
            jdbc.update("update company.jobs set version=version+1 where id=?", job.getId());
            return Map.of(skill, new BigDecimal("90"));
        });
        var staff = new com.rikkei.jobs.common.config.security.principle.AuthPrincipal(UUID.randomUUID(), Role.STAFF, null);
        assertThat(single.forViewer(job.getId(), user, staff, "Bearer x").score()).isEqualTo(100);
        var cached = matchScores.findById(new MatchScoreId(job.getId(), user)).orElseThrow();
        assertThat(cached.getScore()).isEqualTo(80);
        assertThat(cached.isStale()).isTrue();
    }

    @Test void sequentialProfileChangesWithFixedClockStillReplaceCache() {
        var company = saveCompany("0101234326", CompanyStatus.ACTIVE);
        var job = saveJob(company.getId(), JobStatus.APPROVED);
        UUID user = UUID.randomUUID(), skill = UUID.randomUUID();
        jobSkills.save(new JobSkill(job.getId(), skill, true, 60));
        var staff = new com.rikkei.jobs.common.config.security.principle.AuthPrincipal(UUID.randomUUID(), Role.STAFF, null);
        when(applications.members(eq(job.getId()), anyList(), anyString())).thenReturn(Set.of(user));
        when(profileSkills.verifiedScoresBatch(anyList(), anyString())).thenReturn(Map.of(user, Map.of(skill, new BigDecimal("90"))));
        batch.refresh(job.getId(), List.of(user), staff, "Bearer x");
        var first = matchScores.findById(new MatchScoreId(job.getId(), user)).orElseThrow().getComputedAt();
        when(profileSkills.verifiedScores(eq(user), anyString())).thenReturn(Map.of(skill, new BigDecimal("30")));
        single.forViewer(job.getId(), user, staff, "Bearer x");
        var second = matchScores.findById(new MatchScoreId(job.getId(), user)).orElseThrow();
        assertThat(second.getScore()).isEqualTo(50);
        assertThat(second.getComputedAt()).isAfter(first);
        batch.refresh(job.getId(), List.of(user), staff, "Bearer x");
        var third = matchScores.findById(new MatchScoreId(job.getId(), user)).orElseThrow();
        assertThat(third.getScore()).isEqualTo(100);
        assertThat(third.getComputedAt()).isAfter(second.getComputedAt());
    }

    private Map<UUID,Map<UUID,BigDecimal>> profilesBatch(UUID a,UUID b) {
        return profileSkills.verifiedScoresBatch(eq(List.of(a,b)),anyString());
    }
}


