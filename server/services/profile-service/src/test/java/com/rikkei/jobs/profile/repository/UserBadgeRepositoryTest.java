package com.rikkei.jobs.profile.repository;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.profile.entity.Badge;
import com.rikkei.jobs.profile.entity.UserBadge;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03-badges;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=never",
        "logging.level.root=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UserBadgeRepositoryTest {

    @Autowired UserBadgeRepository userBadges;
    @Autowired BadgeRepository badges;

    @Test
    void queriesActiveAndAll() {
        UUID user = UUID.randomUUID();
        Badge java = badges.findByCode("JAVA_PROFICIENT").orElseThrow();

        var revoked = save(user, java.getId(), Instant.parse("2026-12-01T00:00:00Z"));
        revoked.setRevokedAt(Instant.parse("2026-12-02T00:00:00Z"));
        userBadges.saveAndFlush(revoked);
        var active = save(user, java.getId(), Instant.parse("2026-12-03T00:00:00Z"));
        save(UUID.randomUUID(), java.getId(), Instant.parse("2026-12-04T00:00:00Z"));

        assertThat(userBadges.findAllByUserIdAndRevokedAtIsNull(user))
                .extracting(UserBadge::getId).containsExactly(active.getId());
        assertThat(userBadges.findAllByUserId(user))
                .extracting(UserBadge::getId).containsExactlyInAnyOrder(active.getId(), revoked.getId());
    }

    @Test
    void findsBadgeByCodeAndReadsRule() throws Exception {
        Badge java = badges.findByCode("JAVA_PROFICIENT").orElseThrow();
        assertThat(java.getId()).isEqualTo(UUID.fromString("00000000-0000-0000-0002-000000000001"));
        assertThat(java.getRule()).isNotBlank();
        ObjectMapper mapper = new ObjectMapper();
        JsonNode node = mapper.readTree(java.getRule());
        if (node.isTextual()) {
            node = mapper.readTree(node.asText());
        }
        assertThat(node.get("minScore").asInt()).isEqualTo(85);
        assertThat(badges.findByCode("NOPE")).isEmpty();
    }

    private UserBadge save(UUID user, UUID badge, Instant grantedAt) {
        var b = new UserBadge();
        b.setId(UUID.randomUUID());
        b.setUserId(user);
        b.setBadgeId(badge);
        b.setGrantedAt(grantedAt);
        return userBadges.saveAndFlush(b);
    }
}
