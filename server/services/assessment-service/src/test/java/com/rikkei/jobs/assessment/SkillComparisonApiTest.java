package com.rikkei.jobs.assessment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.assessment.client.ProfileSkillClient;
import com.rikkei.jobs.assessment.client.ProfileSkillClient.OwnSkill;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;

/** Kiểm thử tích hợp cho {@code GET /me/skill-comparison} với {@link ProfileSkillClient} giả lập. */
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:dg02_m4_comparison;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "spring.jpa.hibernate.ddl-auto=validate",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret"
})
@AutoConfigureMockMvc
class SkillComparisonApiTest {

    private static final String URL = "/me/skill-comparison";

    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @MockBean ProfileSkillClient profileSkillClient;

    /** Id kỹ năng giả lập cố định theo mã để đối chiếu tất định. */
    private static UUID skillId(String code) {
        return UUID.nameUUIDFromBytes(("skill:" + code).getBytes(StandardCharsets.UTF_8));
    }

    private static OwnSkill ownSkill(String code, BigDecimal verifiedScore, BigDecimal selfScore) {
        return new OwnSkill(skillId(code), code, "Tên " + code, verifiedScore, selfScore);
    }

    private String candidateBearer(UUID userId) {
        return "Bearer " + jwt.generateJwtToken(userId, Role.CANDIDATE, null);
    }

    @Test
    void compareSkills_filtersSelfScoredPreservesOrderAndCalculatesGapAndFlag() throws Exception {
        when(profileSkillClient.readOwnSkills(anyString())).thenReturn(List.of(
                ownSkill("JAVA", BigDecimal.valueOf(82), BigDecimal.valueOf(70)),
                ownSkill("SQL", BigDecimal.valueOf(60), BigDecimal.valueOf(90)),
                ownSkill("GIT", BigDecimal.valueOf(60), BigDecimal.valueOf(20)),
                ownSkill("REACTJS", null, BigDecimal.valueOf(50)),
                ownSkill("DOCKER", BigDecimal.valueOf(80), null),
                ownSkill("TESTING", BigDecimal.ZERO, BigDecimal.ZERO),
                ownSkill("COMMUNICATION", null, BigDecimal.ZERO)));

        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, candidateBearer(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(6))
                .andExpect(jsonPath(
                        "$[*].skill.code",
                        contains("JAVA", "SQL", "GIT", "REACTJS", "TESTING", "COMMUNICATION")))
                .andExpect(jsonPath("$[*].skill.code", not(hasItem("DOCKER"))))
                // 0: JAVA (đo 82, tự 70 -> gap -12, MATCH)
                .andExpect(jsonPath("$[0].skill.id").value(skillId("JAVA").toString()))
                .andExpect(jsonPath("$[0].skill.code").value("JAVA"))
                .andExpect(jsonPath("$[0].skill.name").value("Tên JAVA"))
                .andExpect(jsonPath("$[0].measured").value(82))
                .andExpect(jsonPath("$[0].self").value(70))
                .andExpect(jsonPath("$[0].gap").value(-12))
                .andExpect(jsonPath("$[0].flag").value("MATCH"))
                // 1: SQL (đo 60, tự 90 -> gap 30, OVER)
                .andExpect(jsonPath("$[1].skill.id").value(skillId("SQL").toString()))
                .andExpect(jsonPath("$[1].skill.code").value("SQL"))
                .andExpect(jsonPath("$[1].skill.name").value("Tên SQL"))
                .andExpect(jsonPath("$[1].measured").value(60))
                .andExpect(jsonPath("$[1].self").value(90))
                .andExpect(jsonPath("$[1].gap").value(30))
                .andExpect(jsonPath("$[1].flag").value("OVER"))
                // 2: GIT (đo 60, tự 20 -> gap -40, UNDER)
                .andExpect(jsonPath("$[2].skill.id").value(skillId("GIT").toString()))
                .andExpect(jsonPath("$[2].skill.code").value("GIT"))
                .andExpect(jsonPath("$[2].skill.name").value("Tên GIT"))
                .andExpect(jsonPath("$[2].measured").value(60))
                .andExpect(jsonPath("$[2].self").value(20))
                .andExpect(jsonPath("$[2].gap").value(-40))
                .andExpect(jsonPath("$[2].flag").value("UNDER"))
                // 3: REACTJS (đo null, tự 50 -> measured, gap, flag đều null và khoá có mặt)
                .andExpect(jsonPath("$[3].skill.id").value(skillId("REACTJS").toString()))
                .andExpect(jsonPath("$[3].skill.code").value("REACTJS"))
                .andExpect(jsonPath("$[3].skill.name").value("Tên REACTJS"))
                .andExpect(jsonPath("$[3]").value(hasKey("measured")))
                .andExpect(jsonPath("$[3].measured").value(nullValue()))
                .andExpect(jsonPath("$[3].self").value(50))
                .andExpect(jsonPath("$[3]").value(hasKey("gap")))
                .andExpect(jsonPath("$[3].gap").value(nullValue()))
                .andExpect(jsonPath("$[3]").value(hasKey("flag")))
                .andExpect(jsonPath("$[3].flag").value(nullValue()))
                // 4: TESTING (đo 0, tự 0 -> gap 0, MATCH)
                .andExpect(jsonPath("$[4].skill.id").value(skillId("TESTING").toString()))
                .andExpect(jsonPath("$[4].skill.code").value("TESTING"))
                .andExpect(jsonPath("$[4].skill.name").value("Tên TESTING"))
                .andExpect(jsonPath("$[4].measured").value(0))
                .andExpect(jsonPath("$[4].self").value(0))
                .andExpect(jsonPath("$[4].gap").value(0))
                .andExpect(jsonPath("$[4].flag").value("MATCH"))
                // 5: COMMUNICATION (đo null, tự 0 -> self = 0, measured, gap, flag đều null)
                .andExpect(jsonPath("$[5].skill.id").value(skillId("COMMUNICATION").toString()))
                .andExpect(jsonPath("$[5].skill.code").value("COMMUNICATION"))
                .andExpect(jsonPath("$[5].skill.name").value("Tên COMMUNICATION"))
                .andExpect(jsonPath("$[5]").value(hasKey("measured")))
                .andExpect(jsonPath("$[5].measured").value(nullValue()))
                .andExpect(jsonPath("$[5].self").value(0))
                .andExpect(jsonPath("$[5]").value(hasKey("gap")))
                .andExpect(jsonPath("$[5].gap").value(nullValue()))
                .andExpect(jsonPath("$[5]").value(hasKey("flag")))
                .andExpect(jsonPath("$[5].flag").value(nullValue()));
    }

    @Test
    void compareSkills_whenProfileReturnsEmptyList_returnsEmptyJsonArray() throws Exception {
        when(profileSkillClient.readOwnSkills(anyString())).thenReturn(List.of());

        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, candidateBearer(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void compareSkills_whenOnlyVerifiedScoresExist_returnsEmptyJsonArray() throws Exception {
        when(profileSkillClient.readOwnSkills(anyString())).thenReturn(List.of(
                ownSkill("JAVA", BigDecimal.valueOf(85), null),
                ownSkill("DOCKER", BigDecimal.valueOf(80), null)));

        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, candidateBearer(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    void compareSkills_preservesExactDecimalPrecisionWithoutRounding() throws Exception {
        when(profileSkillClient.readOwnSkills(anyString())).thenReturn(List.of(
                ownSkill("JAVA", BigDecimal.valueOf(60), new BigDecimal("75.000001"))));

        String body = mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, candidateBearer(UUID.randomUUID())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].skill.id").value(skillId("JAVA").toString()))
                .andExpect(jsonPath("$[0].skill.code").value("JAVA"))
                .andExpect(jsonPath("$[0].flag").value("OVER"))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        ObjectMapper exactMapper = new ObjectMapper()
                .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
        JsonNode item = exactMapper.readTree(body).get(0);

        assertThat(item.get("measured").isNumber()).isTrue();
        assertThat(item.get("measured").decimalValue()).isEqualByComparingTo("60");
        assertThat(item.get("self").isNumber()).isTrue();
        assertThat(item.get("self").decimalValue()).isEqualTo(new BigDecimal("75.000001"));
        assertThat(item.get("gap").isNumber()).isTrue();
        assertThat(item.get("gap").decimalValue()).isEqualTo(new BigDecimal("15.000001"));
    }

    @Test
    void compareSkills_forwardsExactAuthorizationHeaderToProfileClient() throws Exception {
        UUID userId = UUID.randomUUID();
        String authorization = candidateBearer(userId);
        when(profileSkillClient.readOwnSkills(anyString())).thenReturn(List.of());

        mvc.perform(get(URL).header(HttpHeaders.AUTHORIZATION, authorization))
                .andExpect(status().isOk());

        ArgumentCaptor<String> headerCaptor = ArgumentCaptor.forClass(String.class);
        verify(profileSkillClient).readOwnSkills(headerCaptor.capture());
        assertThat(headerCaptor.getValue()).isEqualTo(authorization);
    }
}
