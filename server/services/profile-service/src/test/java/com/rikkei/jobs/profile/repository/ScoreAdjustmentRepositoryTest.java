package com.rikkei.jobs.profile.repository;

import com.rikkei.jobs.profile.entity.Skill;
import com.rikkei.jobs.profile.entity.admin.ScoreAdjustment;
import com.rikkei.jobs.profile.repository.admin.ScoreAdjustmentRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;

import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(showSql = false, properties = {
        "spring.datasource.url=jdbc:h2:mem:dg03-adjust;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.sql.init.mode=never",
        "logging.level.root=WARN"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ScoreAdjustmentRepositoryTest {

    @Autowired ScoreAdjustmentRepository repository;
    @Autowired SkillRepository skills;

    @Test
    void queriesActiveAndHistory() {
        UUID user = UUID.randomUUID();
        UUID otherUser = UUID.randomUUID();
        List<Skill> all = skills.findAll();
        UUID skillA = all.get(0).getId();
        UUID skillB = all.get(1).getId();

        var removed = save(user, skillA, "10", Instant.parse("2026-12-01T00:00:00Z"));
        removed.setRemovedAt(Instant.parse("2026-12-02T00:00:00Z"));
        repository.save(removed);
        var active = save(user, skillA, "70", Instant.parse("2026-12-03T00:00:00Z"));
        var activeB = save(user, skillB, "55", Instant.parse("2026-12-04T00:00:00Z"));
        save(otherUser, skillA, "99", Instant.parse("2026-12-05T00:00:00Z"));

        assertThat(repository.findByUserIdAndSkillIdAndRemovedAtIsNull(user, skillA))
                .get().extracting(ScoreAdjustment::getId).isEqualTo(active.getId());

        assertThat(repository.findAllByUserIdAndSkillIdOrderByCreatedAtDescIdAsc(user, skillA))
                .extracting(ScoreAdjustment::getId)
                .containsExactly(active.getId(), removed.getId());

        assertThat(repository.findAllByUserIdAndRemovedAtIsNull(user))
                .extracting(ScoreAdjustment::getId)
                .containsExactlyInAnyOrder(active.getId(), activeB.getId());
    }

    private ScoreAdjustment save(UUID user, UUID skill, String score, Instant createdAt) {
        var a = new ScoreAdjustment();
        a.setId(UUID.randomUUID());
        a.setUserId(user);
        a.setSkillId(skill);
        a.setNewScore(new BigDecimal(score));
        a.setReason("lý do");
        a.setAdminId(UUID.randomUUID());
        a.setCreatedAt(createdAt);
        return repository.saveAndFlush(a);
    }
}
