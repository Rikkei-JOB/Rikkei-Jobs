package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.EnrollmentRow;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.GapRow;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.TargetRow;
import com.rikkei.jobs.learning.repository.UpskillingQueryRepository.UserPage;
import com.rikkei.jobs.learning.util.UpskillingFilter;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/** Kiểm tra truy vấn bước 1 (trang userId theo bộ lọc) trên H2; mỗi test dùng lớp/khoá riêng để không đụng nhau. */
@SpringBootTest(properties = "app.jwt.secret=test_secret_test_secret_test_secret_test_secret")
@ActiveProfiles("h2")
class UpskillingQueryRepositoryTest {

    @Autowired UpskillingQueryRepository repository;
    @Autowired JdbcTemplate jdbc;

    private final List<UUID> userIds = new ArrayList<>();
    private final List<UUID> positionIds = new ArrayList<>();
    private final List<String> courseIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (UUID u : userIds) {
            jdbc.update("DELETE FROM learning.enrollments WHERE user_id = ?", u);
            jdbc.update("DELETE FROM learning.gap_results WHERE user_id = ?", u);
            jdbc.update("DELETE FROM learning.candidate_targets WHERE user_id = ?", u);
            jdbc.update("DELETE FROM learning.candidate_cohorts WHERE user_id = ?", u);
        }
        for (UUID p : positionIds) {
            jdbc.update("DELETE FROM learning.target_positions WHERE id = ?", p);
        }
        for (String c : courseIds) {
            jdbc.update("DELETE FROM learning.skill_course_mappings WHERE lms_course_id = ?", c);
        }
    }

    private UpskillingFilter byClass(String classCode) {
        return new UpskillingFilter(null, classCode, null, null);
    }

    @Test
    void returnsOnlyUsersWithEnrollmentAndCohort() {
        String cls = cls();
        UUID both = cohort("A", cls, "K1");
        enroll(both, EnrollmentStatus.ENROLLED);
        UUID noEnroll = cohort("B", cls, "K1");
        UUID noCohort = newUser();
        enroll(noCohort, EnrollmentStatus.ENROLLED);

        UserPage page = repository.findUserPage(byClass(cls), 1, 20);

        assertThat(page.userIds()).containsExactly(both);
        assertThat(page.userIds()).doesNotContain(noEnroll, noCohort);
        assertThat(page.total()).isEqualTo(1);
    }

    @Test
    void filtersByClassCodeCaseInsensitive() {
        String cls = cls();
        UUID u = cohort("A", cls, "K1");
        enroll(u, EnrollmentStatus.ENROLLED);
        UUID other = cohort("B", cls + "-X", "K1");
        enroll(other, EnrollmentStatus.ENROLLED);

        UserPage page = repository.findUserPage(byClass(cls.toLowerCase()), 1, 20);

        assertThat(page.userIds()).containsExactly(u);
    }

    @Test
    void filtersByCourseName() {
        String cls = cls();
        UUID u1 = cohort("A", cls, "Khoá Java");
        enroll(u1, EnrollmentStatus.ENROLLED);
        UUID u2 = cohort("B", cls, "Khoá Node");
        enroll(u2, EnrollmentStatus.ENROLLED);

        UserPage page =
                repository.findUserPage(new UpskillingFilter("khoá JAVA", cls, null, null), 1, 20);

        assertThat(page.userIds()).containsExactly(u1);
        assertThat(page.total()).isEqualTo(1);
    }

    @Test
    void filtersByStatusMatchesAnyEnrollment() {
        String cls = cls();
        UUID mixed = cohort("A", cls, "K1");
        enroll(mixed, EnrollmentStatus.ENROLLED);
        enroll(mixed, EnrollmentStatus.COMPLETED);
        UUID onlyEnrolled = cohort("B", cls, "K1");
        enroll(onlyEnrolled, EnrollmentStatus.ENROLLED);

        UserPage page =
                repository.findUserPage(
                        new UpskillingFilter(null, cls, EnrollmentStatus.COMPLETED, null), 1, 20);

        assertThat(page.userIds()).containsExactly(mixed);
        assertThat(page.total()).isEqualTo(1);
    }

    @Test
    void filtersBySkillIdOnlyGapAboveZero() {
        String cls = cls();
        UUID skill = UUID.randomUUID();
        UUID missing = cohort("A", cls, "K1");
        enroll(missing, EnrollmentStatus.ENROLLED);
        UUID jobId = UUID.randomUUID();
        targetJob(missing, jobId);
        gap(missing, "JOB", jobId, skill, "10.00");
        UUID achieved = cohort("B", cls, "K1");
        enroll(achieved, EnrollmentStatus.ENROLLED);
        UUID jobId2 = UUID.randomUUID();
        targetJob(achieved, jobId2);
        gap(achieved, "JOB", jobId2, skill, "0.00");

        UserPage page =
                repository.findUserPage(new UpskillingFilter(null, cls, null, skill), 1, 20);

        assertThat(page.userIds()).containsExactly(missing);
        assertThat(page.total()).isEqualTo(1);
    }

    @Test
    void ignoresSnapshotOfOldTarget() {
        String cls = cls();
        UUID skill = UUID.randomUUID();
        UUID u = cohort("A", cls, "K1");
        enroll(u, EnrollmentStatus.ENROLLED);
        UUID oldJob = UUID.randomUUID();
        UUID newJob = UUID.randomUUID();
        // Ảnh chụp thiếu kỹ năng của mục tiêu cũ; mục tiêu hiện hành là newJob nên không được khớp.
        gap(u, "JOB", oldJob, skill, "20.00");
        targetJob(u, newJob);

        UserPage page =
                repository.findUserPage(new UpskillingFilter(null, cls, null, skill), 1, 20);

        assertThat(page.userIds()).isEmpty();
        assertThat(page.total()).isZero();
    }

    @Test
    void matchesGapOfCurrentPositionTarget() {
        String cls = cls();
        UUID skill = UUID.randomUUID();
        UUID u = cohort("A", cls, "K1");
        enroll(u, EnrollmentStatus.ENROLLED);
        UUID pos = position();
        jdbc.update(
                "INSERT INTO learning.candidate_targets (user_id, position_id, job_id, chosen_at)"
                        + " VALUES (?, ?, NULL, ?)",
                u, pos, Timestamp.from(Instant.now()));
        gap(u, "POSITION", pos, skill, "5.00");

        UserPage page =
                repository.findUserPage(new UpskillingFilter(null, cls, null, skill), 1, 20);

        assertThat(page.userIds()).containsExactly(u);
    }

    @Test
    void combinesFilters() {
        String cls = cls();
        UUID skill = UUID.randomUUID();
        UUID match = cohort("A", cls, "K1");
        enroll(match, EnrollmentStatus.IN_PROGRESS);
        UUID j1 = UUID.randomUUID();
        targetJob(match, j1);
        gap(match, "JOB", j1, skill, "10.00");
        UUID wrongStatus = cohort("B", cls, "K1");
        enroll(wrongStatus, EnrollmentStatus.ENROLLED);
        UUID j2 = UUID.randomUUID();
        targetJob(wrongStatus, j2);
        gap(wrongStatus, "JOB", j2, skill, "10.00");
        UUID wrongCourse = cohort("C", cls, "K2");
        enroll(wrongCourse, EnrollmentStatus.IN_PROGRESS);
        UUID j3 = UUID.randomUUID();
        targetJob(wrongCourse, j3);
        gap(wrongCourse, "JOB", j3, skill, "10.00");

        UserPage page =
                repository.findUserPage(
                        new UpskillingFilter("k1", cls, EnrollmentStatus.IN_PROGRESS, skill), 1, 20);

        assertThat(page.userIds()).containsExactly(match);
        assertThat(page.total()).isEqualTo(1);
    }

    @Test
    void ordersByFullNameThenUserId() {
        String cls = cls();
        UUID a = UUID.fromString("00000000-0000-0000-0000-000000000002");
        UUID b = UUID.fromString("00000000-0000-0000-0000-000000000001");
        // Hai người trùng tên: userId nhỏ hơn đứng trước; "An" đứng trước "Bình".
        cohortWithId(a, "Bình", cls, "K1");
        cohortWithId(b, "Bình", cls, "K1");
        UUID an = cohort("An", cls, "K1");
        enroll(a, EnrollmentStatus.ENROLLED);
        enroll(b, EnrollmentStatus.ENROLLED);
        enroll(an, EnrollmentStatus.ENROLLED);

        UserPage page = repository.findUserPage(byClass(cls), 1, 20);

        assertThat(page.userIds()).containsExactly(an, b, a);
    }

    @Test
    void pagesWithTotal() {
        String cls = cls();
        for (String name : List.of("A1", "A2", "A3", "A4", "A5")) {
            enroll(cohort(name, cls, "K1"), EnrollmentStatus.ENROLLED);
        }

        UserPage first = repository.findUserPage(byClass(cls), 1, 2);
        UserPage third = repository.findUserPage(byClass(cls), 3, 2);

        assertThat(first.userIds()).hasSize(2);
        assertThat(third.userIds()).hasSize(1);
        assertThat(first.total()).isEqualTo(5);
        assertThat(third.total()).isEqualTo(5);
    }

    @Test
    void emptyResultHasZeroTotal() {
        UserPage page = repository.findUserPage(byClass("KHONG-TON-TAI-" + UUID.randomUUID()), 1, 20);

        assertThat(page.userIds()).isEmpty();
        assertThat(page.total()).isZero();
    }

    // ---- export: findUserIds và countUsers ----

    @Test
    void findUserIdsMatchesPageOrderAcrossAllPages() {
        String cls = cls();
        // Có cả hai người trùng tên để kiểm tra thứ tự phụ theo user_id.
        for (String name : List.of("E", "C", "A", "D", "B", "C")) {
            enroll(cohort(name, cls, "K1"), EnrollmentStatus.ENROLLED);
        }
        List<UUID> fromPages = new ArrayList<>();
        for (int p = 1; p <= 4; p++) {
            fromPages.addAll(repository.findUserPage(byClass(cls), p, 2).userIds());
        }

        List<UUID> all = repository.findUserIds(byClass(cls), 100);

        assertThat(all).hasSize(6).containsExactlyElementsOf(fromPages);
    }

    @Test
    void findUserIdsAppliesFilters() {
        String cls = cls();
        UUID skill = UUID.randomUUID();
        UUID match = cohort("A", cls, "K1");
        enroll(match, EnrollmentStatus.IN_PROGRESS);
        UUID j1 = UUID.randomUUID();
        targetJob(match, j1);
        gap(match, "JOB", j1, skill, "10.00");
        UUID wrongStatus = cohort("B", cls, "K1");
        enroll(wrongStatus, EnrollmentStatus.ENROLLED);
        UUID j2 = UUID.randomUUID();
        targetJob(wrongStatus, j2);
        gap(wrongStatus, "JOB", j2, skill, "10.00");
        UUID wrongCourse = cohort("C", cls, "K2");
        enroll(wrongCourse, EnrollmentStatus.IN_PROGRESS);
        UUID j3 = UUID.randomUUID();
        targetJob(wrongCourse, j3);
        gap(wrongCourse, "JOB", j3, skill, "10.00");
        UUID otherClass = cohort("D", cls + "-X", "K1");
        enroll(otherClass, EnrollmentStatus.IN_PROGRESS);

        assertThat(repository.findUserIds(byClass(cls), 100))
                .containsExactlyInAnyOrder(match, wrongStatus, wrongCourse);
        assertThat(
                        repository.findUserIds(
                                new UpskillingFilter("k1", cls, EnrollmentStatus.IN_PROGRESS, skill),
                                100))
                .containsExactly(match);
        assertThat(repository.findUserIds(new UpskillingFilter(null, cls, null, skill), 100))
                .containsExactlyInAnyOrder(match, wrongStatus, wrongCourse);
    }

    @Test
    void findUserIdsRespectsLimit() {
        String cls = cls();
        for (String name : List.of("A1", "A2", "A3")) {
            enroll(cohort(name, cls, "K1"), EnrollmentStatus.ENROLLED);
        }
        List<UUID> all = repository.findUserIds(byClass(cls), 100);

        List<UUID> limited = repository.findUserIds(byClass(cls), 2);

        assertThat(limited).containsExactlyElementsOf(all.subList(0, 2));
    }

    @Test
    void findUserIdsZeroLimitReturnsEmpty() {
        String cls = cls();
        enroll(cohort("A", cls, "K1"), EnrollmentStatus.ENROLLED);

        assertThat(repository.findUserIds(byClass(cls), 0)).isEmpty();
        assertThat(repository.findUserIds(byClass(cls), -5)).isEmpty();
    }

    @Test
    void countUsersMatchesFindUserPageTotal() {
        String cls = cls();
        for (String name : List.of("A1", "A2", "A3", "A4")) {
            enroll(cohort(name, cls, "K1"), EnrollmentStatus.ENROLLED);
        }
        cohort("Chưa ghi danh", cls, "K1");
        UpskillingFilter filter = byClass(cls);

        assertThat(repository.countUsers(filter))
                .isEqualTo(4)
                .isEqualTo(repository.findUserPage(filter, 1, 2).total());
        assertThat(repository.countUsers(byClass("KHONG-TON-TAI-" + UUID.randomUUID()))).isZero();
    }

    @Test
    void countUsersIgnoresOldTargetSnapshot() {
        String cls = cls();
        UUID skill = UUID.randomUUID();
        UUID u = cohort("A", cls, "K1");
        enroll(u, EnrollmentStatus.ENROLLED);
        UUID oldJob = UUID.randomUUID();
        UUID newJob = UUID.randomUUID();
        gap(u, "JOB", oldJob, skill, "20.00");
        targetJob(u, newJob);

        assertThat(repository.countUsers(new UpskillingFilter(null, cls, null, skill))).isZero();
    }

    // ---- bước 2: nạp theo lô ----

    @Test
    void enrollmentsByUserGroupsAndOrdersNewestFirst() {
        UUID u1 = newUser();
        UUID u2 = newUser();
        Instant now = Instant.now();
        enrollAt(u1, "C-OLD", now.minusSeconds(100));
        enrollAt(u1, "C-NEW", now);
        enrollAt(u2, "C-X", now);

        Map<UUID, List<EnrollmentRow>> map = repository.enrollmentsByUser(List.of(u1, u2));

        assertThat(map).containsOnlyKeys(u1, u2);
        assertThat(map.get(u1)).extracting(EnrollmentRow::lmsCourseId).containsExactly("C-NEW", "C-OLD");
        assertThat(map.get(u1).get(0).status()).isEqualTo("ENROLLED");
        assertThat(map.get(u1).get(0).progress()).isZero();
        assertThat(map.get(u2)).hasSize(1);
    }

    @Test
    void targetsByUserResolvesPositionName() {
        UUID u = newUser();
        UUID pos = position();
        jdbc.update(
                "INSERT INTO learning.candidate_targets (user_id, position_id, job_id, chosen_at)"
                        + " VALUES (?, ?, NULL, ?)",
                u, pos, Timestamp.from(Instant.now()));

        TargetRow row = repository.targetsByUser(List.of(u)).get(u);

        assertThat(row.type()).isEqualTo(TargetType.POSITION);
        assertThat(row.id()).isEqualTo(pos);
        assertThat(row.name()).isEqualTo("Vị trí thử");
    }

    @Test
    void targetsByUserJobHasNullName() {
        UUID u = newUser();
        UUID job = UUID.randomUUID();
        targetJob(u, job);

        TargetRow row = repository.targetsByUser(List.of(u)).get(u);

        assertThat(row.type()).isEqualTo(TargetType.JOB);
        assertThat(row.id()).isEqualTo(job);
        assertThat(row.name()).isNull();
    }

    @Test
    void targetsByUserOmitsUsersWithoutTarget() {
        UUID withTarget = newUser();
        targetJob(withTarget, UUID.randomUUID());
        UUID without = newUser();

        Map<UUID, TargetRow> map = repository.targetsByUser(List.of(withTarget, without));

        assertThat(map).containsOnlyKeys(withTarget);
    }

    @Test
    void gapsByUserIncludesZeroGapRows() {
        UUID u = newUser();
        UUID job = UUID.randomUUID();
        targetJob(u, job);
        UUID s1 = UUID.randomUUID();
        UUID s2 = UUID.randomUUID();
        gap(u, "JOB", job, s1, "10.00");
        gap(u, "JOB", job, s2, "0.00");

        List<GapRow> rows = repository.gapsByUser(List.of(u)).get(u);

        assertThat(rows).extracting(GapRow::skillId).containsExactlyInAnyOrder(s1, s2);
        assertThat(rows).filteredOn(r -> r.skillId().equals(s2)).singleElement()
                .satisfies(r -> assertThat(r.gap()).isEqualByComparingTo("0"));
    }

    @Test
    void gapsByUserIgnoresOldTargetSnapshot() {
        UUID u = newUser();
        UUID oldJob = UUID.randomUUID();
        UUID newJob = UUID.randomUUID();
        targetJob(u, newJob);
        UUID oldSkill = UUID.randomUUID();
        UUID newSkill = UUID.randomUUID();
        gap(u, "JOB", oldJob, oldSkill, "20.00");
        gap(u, "JOB", newJob, newSkill, "5.00");

        List<GapRow> rows = repository.gapsByUser(List.of(u)).get(u);

        assertThat(rows).extracting(GapRow::skillId).containsExactly(newSkill);
    }

    @Test
    void courseNamesByLmsCourseId() {
        String c1 = "TEST-" + UUID.randomUUID();
        String c2 = "TEST-" + UUID.randomUUID();
        mapping(c1, "Khoá B");
        mapping(c1, "Khoá A");
        mapping(c2, "Khoá C");

        Map<String, String> names = repository.courseNamesByLmsCourseId(List.of(c1, c2));

        assertThat(names).containsEntry(c1, "Khoá A").containsEntry(c2, "Khoá C").hasSize(2);
    }

    @Test
    void emptyInputsReturnEmptyMaps() {
        assertThat(repository.enrollmentsByUser(Set.of())).isEmpty();
        assertThat(repository.targetsByUser(Set.of())).isEmpty();
        assertThat(repository.gapsByUser(Set.of())).isEmpty();
        assertThat(repository.courseNamesByLmsCourseId(Set.of())).isEmpty();
    }

    // ---- truy vấn summary ----

    /** Xoá sạch bốn bảng liên quan để số đếm toàn cục không bị dữ liệu của test khác làm lệch. */
    private void clearAll() {
        jdbc.update("DELETE FROM learning.enrollments");
        jdbc.update("DELETE FROM learning.gap_results");
        jdbc.update("DELETE FROM learning.candidate_targets");
        jdbc.update("DELETE FROM learning.candidate_cohorts");
    }

    @Test
    void countLearningCountsDistinctUsers() {
        clearAll();
        UUID u = cohort("A", cls(), "K1");
        enroll(u, EnrollmentStatus.ENROLLED);
        enroll(u, EnrollmentStatus.IN_PROGRESS);
        UUID v = cohort("B", cls(), "K1");
        enroll(v, EnrollmentStatus.IN_PROGRESS);

        assertThat(repository.countLearning()).isEqualTo(2);
    }

    @Test
    void countLearningExcludesAllCompleted() {
        clearAll();
        UUID u = cohort("A", cls(), "K1");
        enroll(u, EnrollmentStatus.COMPLETED);
        enroll(u, EnrollmentStatus.COMPLETED);

        assertThat(repository.countLearning()).isZero();
    }

    @Test
    void countCompletedRequiresAllCompleted() {
        clearAll();
        UUID done = cohort("A", cls(), "K1");
        enroll(done, EnrollmentStatus.COMPLETED);
        enroll(done, EnrollmentStatus.COMPLETED);
        UUID mixed = cohort("B", cls(), "K1");
        enroll(mixed, EnrollmentStatus.COMPLETED);
        enroll(mixed, EnrollmentStatus.IN_PROGRESS);

        assertThat(repository.countCompleted()).isEqualTo(1);
    }

    @Test
    void countsIgnoreUsersWithoutCohort() {
        clearAll();
        UUID noCohort = newUser();
        enroll(noCohort, EnrollmentStatus.IN_PROGRESS);
        UUID noCohortDone = newUser();
        enroll(noCohortDone, EnrollmentStatus.COMPLETED);

        assertThat(repository.countLearning()).isZero();
        assertThat(repository.countCompleted()).isZero();
    }

    @Test
    void missingSkillCountsCountsDistinctCandidates() {
        clearAll();
        UUID skill = UUID.randomUUID();
        UUID job = UUID.randomUUID();
        for (String name : List.of("A", "B")) {
            UUID u = cohort(name, cls(), "K1");
            enroll(u, EnrollmentStatus.ENROLLED);
            targetJob(u, job);
            gap(u, "JOB", job, skill, "10.00");
        }

        List<UpskillingQueryRepository.MissingSkillCount> rows = repository.missingSkillCounts();

        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).skillId()).isEqualTo(skill);
        assertThat(rows.get(0).candidateCount()).isEqualTo(2);
    }

    @Test
    void missingSkillCountsIgnoresZeroGapAndOldTarget() {
        clearAll();
        UUID zeroSkill = UUID.randomUUID();
        UUID oldSkill = UUID.randomUUID();
        UUID u = cohort("A", cls(), "K1");
        enroll(u, EnrollmentStatus.ENROLLED);
        UUID oldJob = UUID.randomUUID();
        UUID newJob = UUID.randomUUID();
        targetJob(u, newJob);
        gap(u, "JOB", newJob, zeroSkill, "0.00");
        gap(u, "JOB", oldJob, oldSkill, "20.00");

        assertThat(repository.missingSkillCounts()).isEmpty();
    }

    @Test
    void missingSkillCountsOrdersByCountThenSkillId() {
        clearAll();
        UUID lowId = new UUID(0L, 1L);
        UUID highId = new UUID(0L, 2L);
        UUID popular = new UUID(0L, 9L);
        UUID job = UUID.randomUUID();
        for (int i = 0; i < 2; i++) {
            UUID u = cohort("U" + i, cls(), "K1");
            enroll(u, EnrollmentStatus.ENROLLED);
            targetJob(u, job);
            gap(u, "JOB", job, popular, "10.00");
            if (i == 0) {
                gap(u, "JOB", job, highId, "10.00");
                gap(u, "JOB", job, lowId, "10.00");
            }
        }

        List<UpskillingQueryRepository.MissingSkillCount> rows = repository.missingSkillCounts();

        assertThat(rows)
                .extracting(UpskillingQueryRepository.MissingSkillCount::skillId)
                .containsExactly(popular, lowId, highId);
    }

    @Test
    void emptyDatabaseReturnsZeros() {
        clearAll();

        assertThat(repository.countLearning()).isZero();
        assertThat(repository.countCompleted()).isZero();
        assertThat(repository.missingSkillCounts()).isEmpty();
    }

    // ---- hàm dựng dữ liệu ----

    private String cls() {
        return "LOP-" + UUID.randomUUID();
    }

    private UUID newUser() {
        UUID id = UUID.randomUUID();
        userIds.add(id);
        return id;
    }

    private UUID cohort(String fullName, String classCode, String courseName) {
        UUID id = newUser();
        insertCohort(id, fullName, classCode, courseName);
        return id;
    }

    private void cohortWithId(UUID id, String fullName, String classCode, String courseName) {
        userIds.add(id);
        insertCohort(id, fullName, classCode, courseName);
    }

    private void insertCohort(UUID id, String fullName, String classCode, String courseName) {
        jdbc.update(
                "INSERT INTO learning.candidate_cohorts (user_id, full_name, class_code, course_name,"
                        + " synced_at) VALUES (?, ?, ?, ?, ?)",
                id, fullName, classCode, courseName, Timestamp.from(Instant.now()));
    }

    private void enroll(UUID userId, EnrollmentStatus status) {
        if (!userIds.contains(userId)) {
            userIds.add(userId);
        }
        jdbc.update(
                "INSERT INTO learning.enrollments (id, user_id, lms_course_id, skill_id, status, progress,"
                        + " enrolled_at) VALUES (?, ?, ?, ?, ?, 0, ?)",
                UUID.randomUUID(), userId, "TEST-" + UUID.randomUUID(), UUID.randomUUID(),
                status.name(), Timestamp.from(Instant.now()));
    }

    private void targetJob(UUID userId, UUID jobId) {
        jdbc.update(
                "INSERT INTO learning.candidate_targets (user_id, position_id, job_id, chosen_at)"
                        + " VALUES (?, NULL, ?, ?)",
                userId, jobId, Timestamp.from(Instant.now()));
    }

    private UUID position() {
        UUID id = UUID.randomUUID();
        positionIds.add(id);
        jdbc.update(
                "INSERT INTO learning.target_positions (id, code, name) VALUES (?, ?, ?)",
                id, "TEST-" + id, "Vị trí thử");
        return id;
    }

    private void gap(UUID userId, String targetType, UUID targetId, UUID skillId, String gap) {
        jdbc.update(
                "INSERT INTO learning.gap_results (user_id, target_type, target_id, skill_id, mandatory,"
                        + " required, \"current\", gap, computed_at) VALUES (?, ?, ?, ?, true, 50, 0, ?, ?)",
                userId, targetType, targetId, skillId, new java.math.BigDecimal(gap),
                Timestamp.from(Instant.now()));
    }

    private void enrollAt(UUID userId, String courseId, Instant at) {
        jdbc.update(
                "INSERT INTO learning.enrollments (id, user_id, lms_course_id, skill_id, status, progress,"
                        + " enrolled_at) VALUES (?, ?, ?, ?, 'ENROLLED', 0, ?)",
                UUID.randomUUID(), userId, courseId, UUID.randomUUID(), Timestamp.from(at));
    }

    private void mapping(String lmsCourseId, String courseName) {
        courseIds.add(lmsCourseId);
        jdbc.update(
                "INSERT INTO learning.skill_course_mappings (id, skill_id, lms_course_id, course_name,"
                        + " lesson_hint, level_from, level_to) VALUES (?, ?, ?, ?, 'g', 'BASIC', 'FAIR')",
                UUID.randomUUID(), UUID.randomUUID(), lmsCourseId, courseName);
    }
}
