-- Hai mẫu phiếu đánh giá mặc định. Id cố định để seed tất định; skill_code lấy từ danh mục
-- kỹ năng trong docs/conventions.md (mục 6). Trọng số mặc định 1.0 cho mỗi tiêu chí.

INSERT INTO evaluation_templates (id, name, position, context, active) VALUES
    ('a1000000-0000-0000-0000-000000000001', 'Java Backend – Thực tập', 'Java Backend', 'INTERNSHIP', TRUE),
    ('a1000000-0000-0000-0000-000000000002', 'Phỏng vấn kỹ thuật chung', NULL, 'INTERVIEW', TRUE);

INSERT INTO evaluation_criteria (id, template_id, skill_code, description, weight) VALUES
    ('b1000000-0000-0000-0000-000000000001', 'a1000000-0000-0000-0000-000000000001', 'JAVA', 'Nắm vững Java và viết mã đúng, rõ ràng', 1.0),
    ('b1000000-0000-0000-0000-000000000002', 'a1000000-0000-0000-0000-000000000001', 'SPRING_BOOT', 'Xây dựng được chức năng với Spring Boot', 1.0),
    ('b1000000-0000-0000-0000-000000000003', 'a1000000-0000-0000-0000-000000000001', 'SQL', 'Viết truy vấn SQL và thiết kế bảng hợp lý', 1.0),
    ('b1000000-0000-0000-0000-000000000004', 'a1000000-0000-0000-0000-000000000001', 'GIT', 'Dùng Git đúng quy trình (nhánh, commit, pull request)', 1.0),
    ('b1000000-0000-0000-0000-000000000005', 'a1000000-0000-0000-0000-000000000001', 'TEAMWORK', 'Phối hợp và chia sẻ công việc trong nhóm', 1.0),
    ('b2000000-0000-0000-0000-000000000001', 'a1000000-0000-0000-0000-000000000002', 'OOP', 'Hiểu và vận dụng lập trình hướng đối tượng', 1.0),
    ('b2000000-0000-0000-0000-000000000002', 'a1000000-0000-0000-0000-000000000002', 'DSA', 'Cấu trúc dữ liệu và giải thuật, giải quyết bài toán', 1.0),
    ('b2000000-0000-0000-0000-000000000003', 'a1000000-0000-0000-0000-000000000002', 'SQL', 'Nắm kiến thức cơ sở dữ liệu và SQL', 1.0),
    ('b2000000-0000-0000-0000-000000000004', 'a1000000-0000-0000-0000-000000000002', 'COMMUNICATION', 'Trình bày ý tưởng rõ ràng, trả lời đúng trọng tâm', 1.0),
    ('b2000000-0000-0000-0000-000000000005', 'a1000000-0000-0000-0000-000000000002', 'TEAMWORK', 'Thái độ và khả năng làm việc nhóm', 1.0);
