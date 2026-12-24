-- NT-12: ADMIN cấu hình danh mục kỹ năng, trọng số, mẫu phiếu; nhật ký sửa dữ liệu; ứng viên báo dữ liệu sai.
-- score_weights (DG-03) được tạo ở đây trước; DG-03 mở rộng bằng migration ALTER TABLE mới, không tạo lại.
-- Mẫu phiếu đánh giá nằm ở assessment-service (DG-01); ADMIN sửa mẫu qua API của service đó, nhật ký vẫn ghi vào change_logs.

-- Kỹ năng đã có bằng chứng không xoá cứng, chỉ tắt; kỹ năng tắt vẫn giữ nguyên bằng chứng và điểm cũ.
ALTER TABLE skills ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;

-- Trọng số từng nguồn khi gộp điểm (DG-03). Tổng phải bằng 100, kiểm ở API vì CHECK không so được nhiều dòng.
CREATE TABLE score_weights (
    source     VARCHAR(20)              NOT NULL PRIMARY KEY,
    weight     NUMERIC(5, 2)            NOT NULL,
    updated_by UUID,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT ck_score_weights_source CHECK (source IN ('LMS', 'EXAM', 'INTERNSHIP', 'MENTOR')),
    CONSTRAINT ck_score_weights_weight CHECK (weight >= 0 AND weight <= 100)
);

INSERT INTO score_weights (source, weight) VALUES
    ('LMS', 30), ('EXAM', 30), ('INTERNSHIP', 25), ('MENTOR', 15);

-- Nhật ký mọi lần ADMIN sửa dữ liệu. entity_id là text để ghi được cả khoá không phải UUID (ví dụ nguồn trọng số).
CREATE TABLE change_logs (
    id         UUID                     NOT NULL PRIMARY KEY,
    entity     VARCHAR(40)              NOT NULL,
    entity_id  VARCHAR(100)             NOT NULL,
    field      VARCHAR(100)             NOT NULL,
    old_value  VARCHAR(5000),
    new_value  VARCHAR(5000),
    reason     VARCHAR(1000),
    admin_id   UUID                     NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_change_logs_entity CHECK (entity IN ('SKILL', 'SCORE_WEIGHT', 'EVALUATION_TEMPLATE',
        'PROFILE', 'EVIDENCE', 'DATA_REPORT'))
);

CREATE INDEX idx_change_logs_entity_created ON change_logs (entity, created_at);
CREATE INDEX idx_change_logs_created ON change_logs (created_at);

-- Ứng viên báo dữ liệu sai. evidence_title giữ lại tên bằng chứng lúc báo, phòng khi bằng chứng bị xoá do đồng bộ.
CREATE TABLE data_reports (
    id             UUID                     NOT NULL PRIMARY KEY,
    user_id        UUID                     NOT NULL,
    evidence_id    UUID REFERENCES skill_evidences (id) ON DELETE SET NULL,
    evidence_title VARCHAR(255)             NOT NULL,
    skill_name     VARCHAR(255)             NOT NULL,
    content        VARCHAR(2000)            NOT NULL,
    status         VARCHAR(10)              NOT NULL DEFAULT 'OPEN',
    resolution     VARCHAR(2000),
    resolved_by    UUID,
    resolved_at    TIMESTAMP WITH TIME ZONE,
    created_at     TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT ck_data_reports_status CHECK (status IN ('OPEN', 'RESOLVED', 'REJECTED')),
    CONSTRAINT ck_data_reports_content CHECK (LENGTH(TRIM(content)) > 0),
    CONSTRAINT ck_data_reports_resolved CHECK (
        (status = 'OPEN' AND resolved_at IS NULL)
        OR (status <> 'OPEN' AND resolved_at IS NOT NULL AND resolved_by IS NOT NULL AND resolution IS NOT NULL))
);

CREATE INDEX idx_data_reports_status_created ON data_reports (status, created_at);
CREATE INDEX idx_data_reports_user ON data_reports (user_id, created_at);
CREATE INDEX idx_data_reports_evidence ON data_reports (evidence_id);
