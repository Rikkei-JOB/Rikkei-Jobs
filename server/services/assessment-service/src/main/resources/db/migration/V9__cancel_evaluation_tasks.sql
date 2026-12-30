-- DG-04: mentor hủy đánh giá. Việc TODO chưa có phiếu (chưa có mẫu) nên thông tin hủy nằm ở bảng riêng,
-- evaluation_id chỉ có khi hủy từ phiếu nháp. Mỗi mentor hủy tối đa một lần cho một thực tập sinh trong một đợt.
CREATE TABLE evaluation_task_cancellations (
    id            UUID                     NOT NULL,
    user_id       UUID                     NOT NULL,   -- thực tập sinh (users.id của identity)
    batch_id      UUID                     NOT NULL,
    mentor_id     UUID                     NOT NULL,   -- mentor được phân công (users.id của identity)
    evaluation_id UUID,
    reason        VARCHAR(500)             NOT NULL,
    cancelled_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    cancelled_by  UUID                     NOT NULL,
    CONSTRAINT pk_evaluation_task_cancellations PRIMARY KEY (id),
    CONSTRAINT ux_evaluation_task_cancellations_task UNIQUE (mentor_id, user_id, batch_id),
    CONSTRAINT fk_evaluation_task_cancellations_batch FOREIGN KEY (batch_id)
        REFERENCES internship_batch_links (evaluation_batch_id),
    CONSTRAINT fk_evaluation_task_cancellations_evaluation FOREIGN KEY (evaluation_id) REFERENCES evaluations (id),
    CONSTRAINT ck_evaluation_task_cancellations_reason CHECK (TRIM(reason) <> '')
);

ALTER TABLE evaluations DROP CONSTRAINT ck_evaluations_status;
ALTER TABLE evaluations ADD CONSTRAINT ck_evaluations_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'CANCELLED'));

-- Hủy bản nháp xóa phiếu; dòng lịch sử V6.1 trỏ tới phiếu đó vẫn được giữ, chỉ bỏ tham chiếu.
ALTER TABLE legacy_internship_evaluation_duplicates ALTER COLUMN canonical_evaluation_id DROP NOT NULL;
