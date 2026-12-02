package com.rikkei.jobs.learning;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.learning.entity.TargetPosition;
import com.rikkei.jobs.learning.repository.TargetPositionRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/** Kiểm thử tích hợp cho endpoint {@code GET /target-positions} của learning-service. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
@AutoConfigureMockMvc
class TargetPositionApiTest {

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired TargetPositionRepository targetPositionRepository;

    @Test
    void candidateSeesFourPositionsInSeedOrderWithSkillCounts() throws Exception {
        UUID userId = UUID.randomUUID();
        String token = jwt.generateJwtToken(userId, Role.CANDIDATE, null);

        var result = mvc.perform(get("/target-positions")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].id").value("00000000-0000-0000-0004-000000000001"))
                .andExpect(jsonPath("$[0].code").value("JAVA_BACKEND_FRESHER"))
                .andExpect(jsonPath("$[0].skillCount").value(8))
                .andExpect(jsonPath("$[1].code").value("FRONTEND_REACT_FRESHER"))
                .andExpect(jsonPath("$[1].skillCount").value(7))
                .andExpect(jsonPath("$[2].code").value("TESTER"))
                .andExpect(jsonPath("$[2].skillCount").value(7))
                .andExpect(jsonPath("$[3].code").value("FULLSTACK"))
                .andExpect(jsonPath("$[3].skillCount").value(9));

        for (int i = 0; i < 4; i++) {
            result.andExpect(jsonPath("$[" + i + "].id").isNotEmpty())
                    .andExpect(jsonPath("$[" + i + "].name").isNotEmpty())
                    .andExpect(jsonPath("$[" + i + "].description").isNotEmpty());
        }
    }

    @Test
    void withoutTokenIs401() throws Exception {
        mvc.perform(get("/target-positions"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void nonCandidateRolesAre403() throws Exception {
        assertForbidden(jwt.generateJwtToken(UUID.randomUUID(), Role.HR, UUID.randomUUID()));
        for (Role role : List.of(Role.MENTOR, Role.STAFF, Role.ADMIN)) {
            assertForbidden(jwt.generateJwtToken(UUID.randomUUID(), role, null));
        }
    }

    @Test
    @Transactional
    void positionWithoutSkillsHasZeroSkillCount() throws Exception {
        UUID emptyPosId = UUID.fromString("00000000-0000-0000-0004-000000000099");
        targetPositionRepository.saveAndFlush(
                new TargetPosition(emptyPosId, "EMPTY_POS", "Vị trí chưa cấu hình kỹ năng", "Mô tả thử nghiệm"));

        String token = jwt.generateJwtToken(UUID.randomUUID(), Role.CANDIDATE, null);
        mvc.perform(get("/target-positions").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5))
                .andExpect(jsonPath("$[4].id").value(emptyPosId.toString()))
                .andExpect(jsonPath("$[4].code").value("EMPTY_POS"))
                .andExpect(jsonPath("$[4].skillCount").value(0));
    }

    private void assertForbidden(String token) throws Exception {
        mvc.perform(get("/target-positions").header("Authorization", "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }
}
