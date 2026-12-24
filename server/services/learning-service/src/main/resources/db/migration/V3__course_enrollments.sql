-- DT-02: hai bảng phục vụ gợi ý khoá học và ghi danh (course suggestions + enrollments) của learning-service.
-- Flyway tự đặt default schema (learning) nên không ghi tên schema trong file này.
-- Chạy được trên cả PostgreSQL và H2 MODE=PostgreSQL; không FK chéo service.

-- Ánh xạ kỹ năng -> khoá học LMS kèm khoảng bậc khoá học giúp nâng (từ level_from tới level_to).
-- skill_id là id danh mục kỹ năng của profile-service nên không FK chéo service.
-- lms_course_id là mã khoá học bên LMS; course_name chỉ là tên dự phòng khi mock không trả lời.
CREATE TABLE skill_course_mappings (
    id            UUID         NOT NULL,
    skill_id      UUID         NOT NULL,
    lms_course_id VARCHAR(100) NOT NULL,
    course_name   VARCHAR(255) NOT NULL,
    lesson_hint   VARCHAR(500) NOT NULL,
    level_from    VARCHAR(16)  NOT NULL,
    level_to      VARCHAR(16)  NOT NULL,
    CONSTRAINT pk_skill_course_mappings PRIMARY KEY (id),
    CONSTRAINT uq_skill_course_mappings_skill_course UNIQUE (skill_id, lms_course_id),
    CONSTRAINT ck_skill_course_mappings_level_from CHECK (level_from IN ('BASIC', 'FAIR', 'GOOD', 'EXCELLENT')),
    CONSTRAINT ck_skill_course_mappings_level_to CHECK (level_to IN ('BASIC', 'FAIR', 'GOOD', 'EXCELLENT')),
    -- Thứ tự bậc: map bậc sang số rồi so, tuyệt đối không so chuỗi trực tiếp. FAIR->EXCELLENT hợp lệ; GOOD->BASIC bị từ chối.
    CONSTRAINT ck_skill_course_mappings_level_order CHECK (
        CASE level_from WHEN 'BASIC' THEN 1 WHEN 'FAIR' THEN 2 WHEN 'GOOD' THEN 3 WHEN 'EXCELLENT' THEN 4 END
        <= CASE level_to WHEN 'BASIC' THEN 1 WHEN 'FAIR' THEN 2 WHEN 'GOOD' THEN 3 WHEN 'EXCELLENT' THEN 4 END
    )
);

-- Ghi danh khoá học của ứng viên. Mỗi (user_id, lms_course_id) ghi danh đúng một lần, kể cả khi khác skill_id.
-- score lưu ở thang 100 (đã nhân 10 từ mock). evidence_synced_at đánh dấu đã ghi bằng chứng sang profile-service.
CREATE TABLE enrollments (
    id                 UUID                     NOT NULL,
    user_id            UUID                     NOT NULL,
    lms_course_id      VARCHAR(100)             NOT NULL,
    skill_id           UUID                     NOT NULL,
    status             VARCHAR(16)              NOT NULL,
    progress           INTEGER                  NOT NULL DEFAULT 0,
    score              NUMERIC(5, 2),
    enrolled_at        TIMESTAMP WITH TIME ZONE NOT NULL,
    completed_at       TIMESTAMP WITH TIME ZONE,
    evidence_synced_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT pk_enrollments PRIMARY KEY (id),
    CONSTRAINT uq_enrollments_user_course UNIQUE (user_id, lms_course_id),
    CONSTRAINT ck_enrollments_status CHECK (status IN ('ENROLLED', 'IN_PROGRESS', 'COMPLETED')),
    CONSTRAINT ck_enrollments_progress CHECK (progress BETWEEN 0 AND 100),
    CONSTRAINT ck_enrollments_score CHECK (score IS NULL OR score BETWEEN 0 AND 100)
);

-- Index trạng thái cho job đồng bộ. Không cần index (user_id) riêng vì uq_enrollments_user_course đã có index bắt đầu bằng user_id.
CREATE INDEX idx_enrollments_status ON enrollments (status);
