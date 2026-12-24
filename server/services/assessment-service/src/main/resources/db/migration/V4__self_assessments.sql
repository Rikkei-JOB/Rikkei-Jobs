-- DG-02: ứng viên tự khai mức thành thạo kỹ năng. Chỉ dùng cú pháp chạy được trên cả PostgreSQL
-- lẫn H2 MODE=PostgreSQL; không ghi tên schema ở đây (schema do spring.flyway.schemas đặt).

-- Mẫu phiếu có thể gắn mã vị trí mục tiêu để lọc/đề xuất; null nghĩa là không ràng buộc vị trí.
ALTER TABLE evaluation_templates ADD COLUMN target_position_code VARCHAR(100);

CREATE INDEX idx_evaluation_templates_target_position_code
    ON evaluation_templates (target_position_code);

-- Một lần ứng viên tự đánh giá theo một mẫu phiếu; mỗi lần là một bản ghi, giữ lịch sử theo thời điểm.
CREATE TABLE self_assessments (
    id           UUID                     NOT NULL,
    user_id      UUID                     NOT NULL,   -- ứng viên tự khai (users.id của identity)
    template_id  UUID                     NOT NULL,   -- mẫu phiếu dùng để tự khai
    submitted_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_self_assessments PRIMARY KEY (id),
    CONSTRAINT fk_self_assessments_template FOREIGN KEY (template_id) REFERENCES evaluation_templates (id)
);

CREATE INDEX idx_self_assessments_user_submitted ON self_assessments (user_id, submitted_at DESC);

-- Điểm tự khai từng kỹ năng của một lần tự đánh giá; skill_id là UUID danh mục kỹ năng của
-- profile-service, không có khoá ngoại chéo service. Xoá lần tự đánh giá thì xoá luôn điểm của nó.
CREATE TABLE self_assessment_scores (
    assessment_id UUID    NOT NULL,
    skill_id      UUID    NOT NULL,
    score         INTEGER NOT NULL,
    note          TEXT,
    CONSTRAINT pk_self_assessment_scores PRIMARY KEY (assessment_id, skill_id),
    CONSTRAINT fk_self_assessment_scores_assessment FOREIGN KEY (assessment_id)
        REFERENCES self_assessments (id) ON DELETE CASCADE,
    CONSTRAINT ck_self_assessment_scores_score CHECK (score BETWEEN 0 AND 100)
);

-- Khoá tự khai theo người dùng: mỗi ứng viên nhiều nhất một dòng, dùng để điều tiết tần suất tự khai.
CREATE TABLE self_assessment_locks (
    user_id UUID NOT NULL,
    CONSTRAINT pk_self_assessment_locks PRIMARY KEY (user_id)
);
