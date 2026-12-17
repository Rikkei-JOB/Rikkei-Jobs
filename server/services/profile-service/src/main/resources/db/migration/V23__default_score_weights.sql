-- DG-03: đặt lại trọng số nguồn mặc định thành LMS 30, EXAM 20, INTERNSHIP 25, MENTOR 25.
-- Chỉ áp khi CHƯA admin nào sửa trọng số: điều kiện kiểm ở mức TOÀN BẢNG
-- (WHERE NOT EXISTS ... updated_by IS NOT NULL), KHÔNG kiểm theo từng dòng.
-- Lý do: ScoreWeightService chỉ gán updated_by cho dòng có weight thực sự đổi, nên nếu
-- kiểm theo dòng, ta có thể ghi đè vài dòng mà bỏ qua vài dòng admin đã cân chỉnh,
-- làm tổng trọng số lệch khỏi 100. Kiểm toàn bảng đảm bảo: còn nguyên seed cũ thì đặt lại
-- cả 4 nguồn cùng lúc (tổng = 100); đã có bất kỳ dấu vết sửa nào thì giữ nguyên toàn bộ.
UPDATE score_weights
SET weight = CASE source
        WHEN 'LMS' THEN 30
        WHEN 'EXAM' THEN 20
        WHEN 'INTERNSHIP' THEN 25
        WHEN 'MENTOR' THEN 25
        ELSE weight
    END
WHERE NOT EXISTS (SELECT 1 FROM score_weights w WHERE w.updated_by IS NOT NULL);
