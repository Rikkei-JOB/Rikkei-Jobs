-- Schema assessment do Flyway tạo và đặt làm mặc định (spring.flyway.schemas), nên không ghi tên schema ở đây.
-- Chỉ dùng cú pháp chạy được trên cả PostgreSQL lẫn H2 MODE=PostgreSQL.

-- Mẫu phiếu đánh giá (template) do hệ thống seed; mentor chọn một mẫu khi tạo phiếu.
CREATE TABLE evaluation_templates (
    id       UUID         NOT NULL,
    name     VARCHAR(255) NOT NULL,
    position VARCHAR(255),                       -- vị trí/ngành áp dụng, dùng để lọc
    context  VARCHAR(20)  NOT NULL,              -- INTERNSHIP | INTERVIEW
    active   BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT pk_evaluation_templates PRIMARY KEY (id),
    CONSTRAINT ck_evaluation_templates_context CHECK (context IN ('INTERNSHIP', 'INTERVIEW'))
);

-- Tiêu chí của mẫu; skill_code là mã kỹ năng của profile-service, không có khoá ngoại chéo service.
CREATE TABLE evaluation_criteria (
    id          UUID            NOT NULL,
    template_id UUID            NOT NULL,
    skill_code  VARCHAR(100)    NOT NULL,
    description VARCHAR(500)    NOT NULL,
    weight      NUMERIC(20, 12) NOT NULL,
    CONSTRAINT pk_evaluation_criteria PRIMARY KEY (id),
    CONSTRAINT fk_evaluation_criteria_template FOREIGN KEY (template_id) REFERENCES evaluation_templates (id),
    CONSTRAINT ck_evaluation_criteria_weight CHECK (weight > 0)
);

CREATE INDEX idx_evaluation_criteria_template_id ON evaluation_criteria (template_id);

-- Phiếu đánh giá của mentor cho một ứng viên.
CREATE TABLE evaluations (
    id                 UUID                     NOT NULL,
    template_id        UUID                     NOT NULL,
    user_id            UUID                     NOT NULL,   -- ứng viên (users.id của identity)
    mentor_id          UUID                     NOT NULL,   -- người tạo phiếu (users.id của identity)
    context            VARCHAR(20)              NOT NULL,
    batch_id           UUID,                                -- đợt thực tập, chưa kiểm ở DG-01
    interview_round_id UUID,                                -- vòng phỏng vấn, chưa kiểm ở DG-01
    status             VARCHAR(20)              NOT NULL DEFAULT 'DRAFT',
    overall_comment    TEXT,
    submitted_at       TIMESTAMP WITH TIME ZONE,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_evaluations PRIMARY KEY (id),
    CONSTRAINT fk_evaluations_template FOREIGN KEY (template_id) REFERENCES evaluation_templates (id),
    CONSTRAINT ck_evaluations_context CHECK (context IN ('INTERNSHIP', 'INTERVIEW')),
    CONSTRAINT ck_evaluations_status CHECK (status IN ('DRAFT', 'SUBMITTED'))
);

CREATE INDEX idx_evaluations_user_id ON evaluations (user_id);
CREATE INDEX idx_evaluations_mentor_id ON evaluations (mentor_id);

-- Điểm từng tiêu chí của một phiếu; PUT thay toàn bộ tập điểm của phiếu.
CREATE TABLE evaluation_scores (
    evaluation_id UUID    NOT NULL,
    criterion_id  UUID    NOT NULL,
    score         INTEGER NOT NULL,
    comment       TEXT,
    CONSTRAINT pk_evaluation_scores PRIMARY KEY (evaluation_id, criterion_id),
    CONSTRAINT fk_evaluation_scores_evaluation FOREIGN KEY (evaluation_id) REFERENCES evaluations (id) ON DELETE CASCADE,
    CONSTRAINT fk_evaluation_scores_criterion FOREIGN KEY (criterion_id) REFERENCES evaluation_criteria (id),
    CONSTRAINT ck_evaluation_scores_score CHECK (score BETWEEN 0 AND 100)
);
