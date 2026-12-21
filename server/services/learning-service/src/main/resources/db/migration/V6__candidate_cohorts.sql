-- DT-04: bảng candidate_cohorts của learning-service.
-- Đây là bản sao tên/lớp/khoá của ứng viên từ profile-service (không FK chéo service), dùng để M2 truy vấn gộp theo lớp/khoá.
-- synced_at là thời điểm đồng bộ cuối cùng của dòng này.
-- Flyway tự đặt default schema (learning) nên không ghi tên schema trong file này.
-- Chạy được trên cả PostgreSQL và H2 MODE=PostgreSQL.
CREATE TABLE candidate_cohorts (
    user_id     UUID                     NOT NULL,
    full_name   VARCHAR(255)             NOT NULL,
    class_code  VARCHAR(100)             NOT NULL,
    course_name VARCHAR(255)             NOT NULL,
    synced_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_candidate_cohorts PRIMARY KEY (user_id)
);

CREATE INDEX idx_candidate_cohorts_class_course ON candidate_cohorts (class_code, course_name);
