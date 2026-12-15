-- Nới cột ghi chú vòng phỏng vấn để chứa HTML rich text của mentor (tối đa 50.000 ký tự).
-- Cú pháp ALTER COLUMN ... TYPE chạy được trên cả PostgreSQL và H2; chỉ đổi kiểu, giữ nguyên dữ liệu.
ALTER TABLE interview_rounds ALTER COLUMN note TYPE VARCHAR(50000);
ALTER TABLE interview_round_revisions ALTER COLUMN old_note TYPE VARCHAR(50000);
ALTER TABLE interview_round_revisions ALTER COLUMN new_note TYPE VARCHAR(50000);
