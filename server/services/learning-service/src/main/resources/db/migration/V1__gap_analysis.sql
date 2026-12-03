-- DT-01: bốn bảng phục vụ phân tích khoảng thiếu kỹ năng (gap analysis) của learning-service.
-- Flyway tự đặt default schema (learning) nên không ghi tên schema trong file này.

-- Danh mục vị trí mục tiêu; kỹ năng yêu cầu của vị trí nằm ở bảng position_skills.
CREATE TABLE target_positions (
    id          UUID          NOT NULL,
    code        VARCHAR(64)   NOT NULL,
    name        VARCHAR(255)  NOT NULL,
    description VARCHAR(1000),
    CONSTRAINT pk_target_positions PRIMARY KEY (id),
    CONSTRAINT uq_target_positions_code UNIQUE (code)
);

-- Kỹ năng yêu cầu của mỗi vị trí. skill_id là id danh mục của profile-service nên không FK chéo service.
CREATE TABLE position_skills (
    position_id UUID    NOT NULL,
    skill_id    UUID    NOT NULL,
    mandatory   BOOLEAN NOT NULL,
    min_score   INTEGER NOT NULL,
    CONSTRAINT pk_position_skills PRIMARY KEY (position_id, skill_id),
    CONSTRAINT fk_position_skills_position FOREIGN KEY (position_id) REFERENCES target_positions (id),
    CONSTRAINT ck_position_skills_min_score CHECK (min_score BETWEEN 1 AND 100)
);

-- Mục tiêu nghề nghiệp ứng viên chọn: một vị trí hoặc một tin tuyển dụng (job). Mỗi ứng viên giữ đúng một dòng, đổi mục tiêu là ghi đè.
CREATE TABLE candidate_targets (
    user_id     UUID                     NOT NULL,
    position_id UUID,
    job_id      UUID,
    chosen_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_candidate_targets PRIMARY KEY (user_id),
    CONSTRAINT fk_candidate_targets_position FOREIGN KEY (position_id) REFERENCES target_positions (id),
    CONSTRAINT ck_candidate_targets_one_target CHECK (
        (position_id IS NULL AND job_id IS NOT NULL)
        OR (position_id IS NOT NULL AND job_id IS NULL)
    )
);

-- Ảnh chụp kết quả phân tích khoảng thiếu; lưu cả kỹ năng đã đạt (gap = 0) để dựng lại readiness.
-- target_id trỏ tới vị trí hoặc job tùy target_type nên không có FK (job thuộc service khác).
CREATE TABLE gap_results (
    user_id     UUID                     NOT NULL,
    target_type VARCHAR(16)              NOT NULL,
    target_id   UUID                     NOT NULL,
    skill_id    UUID                     NOT NULL,
    mandatory   BOOLEAN                  NOT NULL,
    required    INTEGER                  NOT NULL,
    "current"   NUMERIC(5, 2)            NOT NULL,
    gap         NUMERIC(5, 2)            NOT NULL,
    computed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_gap_results PRIMARY KEY (user_id, target_type, target_id, skill_id),
    CONSTRAINT ck_gap_results_target_type CHECK (target_type IN ('POSITION', 'JOB')),
    CONSTRAINT ck_gap_results_gap CHECK (gap >= 0)
);
