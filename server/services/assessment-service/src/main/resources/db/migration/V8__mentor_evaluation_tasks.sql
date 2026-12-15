-- DG-04: danh sách "Cần đánh giá" lọc phiếu theo mentor và trạng thái. Chỉ mục mới bao luôn truy vấn theo mentor_id.
CREATE INDEX idx_evaluations_mentor_status ON evaluations (mentor_id, status);
DROP INDEX idx_evaluations_mentor_id;

-- Mỗi mentor chỉ có một phiếu cho một vòng phỏng vấn (tương tự ràng buộc theo đợt thực tập ở V7).
ALTER TABLE evaluations ADD CONSTRAINT ux_evaluation_interview_mentor UNIQUE (interview_round_id, mentor_id);

-- Phiếu nháp lưu được nhận xét của tiêu chí chưa chấm điểm; khi gửi vẫn bắt buộc đủ điểm.
ALTER TABLE evaluation_scores ALTER COLUMN score DROP NOT NULL;
