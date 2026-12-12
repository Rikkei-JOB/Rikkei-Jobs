package com.rikkei.jobs.learning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Ánh xạ kỹ năng sang khoá học LMS, kèm khoảng bậc khoá học giúp nâng (từ levelFrom tới levelTo).
 * Id được gán tay vì seed V4 cấp id cố định.
 */
@Entity
@Table(name = "skill_course_mappings")
@Getter
@Setter
@NoArgsConstructor
public class SkillCourseMapping {

    @Id
    @Column(name = "id")
    private UUID id;

    /** Id danh mục kỹ năng của profile-service (không FK chéo service). */
    @Column(name = "skill_id", nullable = false)
    private UUID skillId;

    /** Mã khoá học bên LMS. */
    @Column(name = "lms_course_id", nullable = false, length = 100)
    private String lmsCourseId;

    /** Tên dự phòng khi mock LMS không trả lời. */
    @Column(name = "course_name", nullable = false)
    private String courseName;

    @Column(name = "lesson_hint", nullable = false, length = 500)
    private String lessonHint;

    @Enumerated(EnumType.STRING)
    @Column(name = "level_from", nullable = false, length = 16)
    private SkillLevel levelFrom;

    @Enumerated(EnumType.STRING)
    @Column(name = "level_to", nullable = false, length = 16)
    private SkillLevel levelTo;
}
