-- DT-03: hai bảng lộ trình học bổ sung theo khoảng thiếu (learning_paths + learning_path_steps).
-- Flyway tự đặt default schema (learning) nên không ghi tên schema trong file này.
-- Chạy được trên cả PostgreSQL và H2 MODE=PostgreSQL; không FK chéo service.

-- Lộ trình của một ứng viên theo mục tiêu (vị trí hoặc tin tuyển dụng).
-- user_id, target_id là id của service khác nên không FK chéo service.
-- Mỗi người chỉ có tối đa MỘT lộ trình ACTIVE. H2 không hỗ trợ unique index một phần
-- (WHERE status = 'ACTIVE') nên dùng cột active_user_id: bằng user_id khi ACTIVE, NULL khi ARCHIVED,
-- kèm UNIQUE(active_user_id). NULL không đụng nhau nên nhiều lộ trình ARCHIVED của cùng một người vẫn hợp lệ.
CREATE TABLE learning_paths (
    id                 UUID                     NOT NULL,
    user_id            UUID                     NOT NULL,
    target_type        VARCHAR(16)              NOT NULL,
    target_id          UUID                     NOT NULL,
    readiness_at_start INTEGER                  NOT NULL,
    status             VARCHAR(16)              NOT NULL,
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    archived_at        TIMESTAMP WITH TIME ZONE,
    active_user_id     UUID,
    CONSTRAINT pk_learning_paths PRIMARY KEY (id),
    CONSTRAINT uq_learning_paths_active_user UNIQUE (active_user_id),
    CONSTRAINT ck_learning_paths_target_type CHECK (target_type IN ('POSITION', 'JOB')),
    CONSTRAINT ck_learning_paths_readiness CHECK (readiness_at_start BETWEEN 0 AND 100),
    CONSTRAINT ck_learning_paths_status CHECK (status IN ('ACTIVE', 'ARCHIVED')),
    -- ACTIVE: active_user_id = user_id và chưa lưu trữ; ARCHIVED: bỏ active_user_id và bắt buộc có archived_at.
    CONSTRAINT ck_learning_paths_active_state CHECK (
        (status = 'ACTIVE' AND active_user_id = user_id AND archived_at IS NULL)
        OR (status = 'ARCHIVED' AND active_user_id IS NULL AND archived_at IS NOT NULL)
    )
);

-- Danh sách lộ trình của một người, mới nhất trước.
CREATE INDEX idx_learning_paths_user_created ON learning_paths (user_id, created_at DESC);

-- Các bước (khoá học) của lộ trình, sắp theo step_order bắt đầu từ 1.
-- skill_id là id danh mục kỹ năng của profile-service; lms_course_id là mã khoá học bên LMS (không FK).
-- Xoá lộ trình thì xoá luôn các bước.
CREATE TABLE learning_path_steps (
    path_id       UUID                     NOT NULL,
    step_order    INTEGER                  NOT NULL,
    skill_id      UUID                     NOT NULL,
    lms_course_id VARCHAR(100)             NOT NULL,
    mandatory     BOOLEAN                  NOT NULL,
    status        VARCHAR(16)              NOT NULL,
    done_at       TIMESTAMP WITH TIME ZONE,
    CONSTRAINT pk_learning_path_steps PRIMARY KEY (path_id, step_order),
    CONSTRAINT fk_learning_path_steps_path FOREIGN KEY (path_id) REFERENCES learning_paths (id) ON DELETE CASCADE,
    -- Một khoá học chỉ xuất hiện một lần trong cùng lộ trình.
    CONSTRAINT uq_learning_path_steps_path_course UNIQUE (path_id, lms_course_id),
    CONSTRAINT ck_learning_path_steps_order CHECK (step_order >= 1),
    CONSTRAINT ck_learning_path_steps_status CHECK (status IN ('TODO', 'DOING', 'DONE')),
    -- done_at bắt buộc khi DONE và phải rỗng ở các trạng thái còn lại.
    CONSTRAINT ck_learning_path_steps_done_at CHECK (
        (status = 'DONE' AND done_at IS NOT NULL)
        OR (status <> 'DONE' AND done_at IS NULL)
    )
);
