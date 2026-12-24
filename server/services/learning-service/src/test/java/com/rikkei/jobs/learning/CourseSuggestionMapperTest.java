package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.learning.dto.response.CourseOptionResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionItemResponse;
import com.rikkei.jobs.learning.dto.response.CourseSuggestionResponse;
import com.rikkei.jobs.learning.dto.response.EnrollmentSummaryResponse;
import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.SkillRefResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.Enrollment;
import com.rikkei.jobs.learning.entity.EnrollmentStatus;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.entity.SkillLevel;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.mapper.CourseSuggestionMapper;
import com.rikkei.jobs.learning.util.GapPriority;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CourseSuggestionMapperTest {

    private final CourseSuggestionMapper mapper = new CourseSuggestionMapper();

    private static Enrollment enrollment(Instant completedAt) {
        Enrollment e = new Enrollment();
        e.setSkillId(UUID.randomUUID());
        e.setStatus(EnrollmentStatus.IN_PROGRESS);
        e.setProgress(45);
        e.setScore(new BigDecimal("72.50"));
        e.setEnrolledAt(Instant.parse("2026-11-01T00:00:00Z"));
        e.setCompletedAt(completedAt);
        return e;
    }

    private static SkillCourseMapping mapping() {
        SkillCourseMapping m = new SkillCourseMapping();
        m.setId(UUID.randomUUID());
        m.setSkillId(UUID.randomUUID());
        m.setLmsCourseId("course-1");
        m.setCourseName("Tên dự phòng");
        m.setLessonHint("Học chương 1 đến 3");
        m.setLevelFrom(SkillLevel.BASIC);
        m.setLevelTo(SkillLevel.GOOD);
        return m;
    }

    private static GapItemResponse gap() {
        return new GapItemResponse(
                new SkillRefResponse(UUID.randomUUID(), "JAVA", "Java"),
                true, 70, new BigDecimal("12.50"), new BigDecimal("57.50"), GapPriority.MEDIUM);
    }

    @Test
    void summaryOfNullIsNull() {
        assertThat(mapper.summary(null)).isNull();
    }

    @Test
    void summaryMapsAllFields() {
        Enrollment e = enrollment(null);

        EnrollmentSummaryResponse s = mapper.summary(e);

        assertThat(s.skillId()).isEqualTo(e.getSkillId());
        assertThat(s.status()).isEqualTo(EnrollmentStatus.IN_PROGRESS);
        assertThat(s.progress()).isEqualTo(45);
        assertThat(s.score()).isEqualByComparingTo("72.50");
        assertThat(s.enrolledAt()).isEqualTo(e.getEnrolledAt());
        assertThat(s.completedAt()).isNull();

        Instant done = Instant.parse("2026-12-01T00:00:00Z");
        assertThat(mapper.summary(enrollment(done)).completedAt()).isEqualTo(done);
    }

    @Test
    void optionUsesMockNameAndMappingFields() {
        SkillCourseMapping m = mapping();
        Enrollment e = enrollment(null);

        CourseOptionResponse o = mapper.option(m, "Tên từ mock", e);

        assertThat(o.name()).isEqualTo("Tên từ mock").isNotEqualTo(m.getCourseName());
        assertThat(o.lmsCourseId()).isEqualTo("course-1");
        assertThat(o.lessonHint()).isEqualTo("Học chương 1 đến 3");
        assertThat(o.levelFrom()).isEqualTo(SkillLevel.BASIC);
        assertThat(o.levelTo()).isEqualTo(SkillLevel.GOOD);
        assertThat(o.enrollment()).isEqualTo(mapper.summary(e));
        assertThat(mapper.option(m, "Tên từ mock", null).enrollment()).isNull();
    }

    @Test
    void itemKeepsGapFieldsAndCopiesCourses() {
        GapItemResponse g = gap();
        List<CourseOptionResponse> courses = new ArrayList<>();
        courses.add(mapper.option(mapping(), "A", null));

        CourseSuggestionItemResponse item = mapper.item(g, SkillLevel.BASIC, courses);

        assertThat(item.skill()).isEqualTo(g.skill());
        assertThat(item.current()).isEqualByComparingTo("12.50");
        assertThat(item.required()).isEqualTo(70);
        assertThat(item.gap()).isEqualByComparingTo("57.50");
        assertThat(item.level()).isEqualTo(SkillLevel.BASIC);
        assertThat(item.courses()).hasSize(1);
        courses.clear();
        assertThat(item.courses()).hasSize(1);
        assertThatThrownBy(() -> item.courses().add(null)).isInstanceOf(UnsupportedOperationException.class);
        assertThat(mapper.item(g, SkillLevel.FAIR, List.of()).courses()).isEmpty();
    }

    @Test
    void responseCopiesItems() {
        TargetResponse target = new TargetResponse(TargetType.POSITION, UUID.randomUUID(), "Backend");
        List<CourseSuggestionItemResponse> items = new ArrayList<>();
        items.add(mapper.item(gap(), SkillLevel.BASIC, List.of()));

        CourseSuggestionResponse r = mapper.response(target, items);

        assertThat(r.target()).isEqualTo(target);
        assertThat(r.items()).hasSize(1);
        assertThatThrownBy(() -> r.items().add(null)).isInstanceOf(UnsupportedOperationException.class);
        assertThat(mapper.response(target, List.of()).items()).isEmpty();
    }
}
