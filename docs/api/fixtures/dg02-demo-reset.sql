-- Chỉ dùng trong DB dev dùng-xong-bỏ, chạy sau khi Flyway đã migrate (identity và assessment).
-- Xoá lịch sử tự đánh giá và khoá 7 ngày (DG-02) chỉ cho 3 người dùng mẫu (lms-sv-001, lms-sv-002, lms-sv-003)
-- để có thể chạy lại luồng tự đánh giá từ đầu mà không bị chặn 409 SELF_ASSESSMENT_TOO_SOON.
-- Điểm con trong self_assessment_scores tự xoá nhờ ON DELETE CASCADE. Chạy lại nhiều lần không lỗi.
BEGIN;
SET LOCAL search_path TO assessment, public;

DELETE FROM self_assessments
WHERE user_id IN (
    SELECT id FROM public.users
    WHERE lms_user_id IN ('lms-sv-001', 'lms-sv-002', 'lms-sv-003')
);

DELETE FROM self_assessment_locks
WHERE user_id IN (
    SELECT id FROM public.users
    WHERE lms_user_id IN ('lms-sv-001', 'lms-sv-002', 'lms-sv-003')
);

COMMIT;
-- Điểm tự khai đã ghi sang profile-service (skill_scores.self_score) sẽ được ghi đè khi gửi lại tự đánh giá.
