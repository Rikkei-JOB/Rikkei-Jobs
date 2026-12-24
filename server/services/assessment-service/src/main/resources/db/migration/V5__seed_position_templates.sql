-- DG-02: seed mẫu phiếu theo vị trí thực tập. Gắn mã vị trí (target_position_code) cho mẫu Java Backend
-- đã có và thêm 3 mẫu mới (Frontend ReactJS, Tester, Fullstack). Mã kỹ năng tiêu chí lấy từ kỹ năng
-- bắt buộc của vị trí trong learning-service; trọng số 1.0; sort_order 1..n theo thứ tự tiêu chí.
-- Chỉ dùng cú pháp chạy được trên cả PostgreSQL lẫn H2 MODE=PostgreSQL; không ghi tên schema ở đây.

-- Mẫu Java Backend đã seed ở V2: gắn mã vị trí mục tiêu, giữ nguyên 5 tiêu chí hiện có.
UPDATE evaluation_templates
    SET target_position_code = 'JAVA_BACKEND_FRESHER'
    WHERE id = 'a1000000-0000-0000-0000-000000000001';

-- Ba mẫu phiếu mới cho thực tập, mỗi mẫu gắn mã vị trí mục tiêu tương ứng.
INSERT INTO evaluation_templates (id, name, position, context, active, target_position_code) VALUES
    ('a1000000-0000-0000-0000-000000000003', 'Frontend ReactJS – Thực tập', 'Frontend ReactJS', 'INTERNSHIP', TRUE, 'FRONTEND_REACT_FRESHER'),
    ('a1000000-0000-0000-0000-000000000004', 'Tester – Thực tập', 'Tester', 'INTERNSHIP', TRUE, 'TESTER'),
    ('a1000000-0000-0000-0000-000000000005', 'Fullstack – Thực tập', 'Fullstack', 'INTERNSHIP', TRUE, 'FULLSTACK');

-- Tiêu chí mẫu Frontend ReactJS (id b3...).
INSERT INTO evaluation_criteria (id, template_id, skill_code, description, weight, sort_order) VALUES
    ('b3000000-0000-0000-0000-000000000001', 'a1000000-0000-0000-0000-000000000003', 'HTML_CSS', 'Dựng giao diện bằng HTML và CSS đúng chuẩn, bố cục responsive', 1.0, 1),
    ('b3000000-0000-0000-0000-000000000002', 'a1000000-0000-0000-0000-000000000003', 'JAVASCRIPT', 'Thành thạo JavaScript và xử lý bất đồng bộ', 1.0, 2),
    ('b3000000-0000-0000-0000-000000000003', 'a1000000-0000-0000-0000-000000000003', 'REACTJS', 'Xây dựng component ReactJS, quản lý state và vòng đời', 1.0, 3),
    ('b3000000-0000-0000-0000-000000000004', 'a1000000-0000-0000-0000-000000000003', 'CLEAN_CODE', 'Viết mã sạch, dễ đọc và dễ bảo trì', 1.0, 4),
    ('b3000000-0000-0000-0000-000000000005', 'a1000000-0000-0000-0000-000000000003', 'GIT', 'Dùng Git đúng quy trình (nhánh, commit, pull request)', 1.0, 5);

-- Tiêu chí mẫu Tester (id b4...).
INSERT INTO evaluation_criteria (id, template_id, skill_code, description, weight, sort_order) VALUES
    ('b4000000-0000-0000-0000-000000000001', 'a1000000-0000-0000-0000-000000000004', 'TESTING', 'Thiết kế test case và kiểm thử phần mềm có hệ thống', 1.0, 1),
    ('b4000000-0000-0000-0000-000000000002', 'a1000000-0000-0000-0000-000000000004', 'SQL', 'Viết truy vấn SQL để kiểm tra và đối chiếu dữ liệu', 1.0, 2),
    ('b4000000-0000-0000-0000-000000000003', 'a1000000-0000-0000-0000-000000000004', 'REST_API', 'Kiểm thử REST API, đọc hiểu request và response', 1.0, 3),
    ('b4000000-0000-0000-0000-000000000004', 'a1000000-0000-0000-0000-000000000004', 'COMMUNICATION', 'Báo cáo lỗi rõ ràng, trao đổi đúng trọng tâm', 1.0, 4),
    ('b4000000-0000-0000-0000-000000000005', 'a1000000-0000-0000-0000-000000000004', 'AGILE', 'Làm việc theo quy trình Agile, phối hợp theo sprint', 1.0, 5);

-- Tiêu chí mẫu Fullstack (id b5...).
INSERT INTO evaluation_criteria (id, template_id, skill_code, description, weight, sort_order) VALUES
    ('b5000000-0000-0000-0000-000000000001', 'a1000000-0000-0000-0000-000000000005', 'JAVA', 'Nắm vững Java và viết mã đúng, rõ ràng', 1.0, 1),
    ('b5000000-0000-0000-0000-000000000002', 'a1000000-0000-0000-0000-000000000005', 'SPRING_BOOT', 'Xây dựng được chức năng backend với Spring Boot', 1.0, 2),
    ('b5000000-0000-0000-0000-000000000003', 'a1000000-0000-0000-0000-000000000005', 'SQL', 'Viết truy vấn SQL và thiết kế bảng hợp lý', 1.0, 3),
    ('b5000000-0000-0000-0000-000000000004', 'a1000000-0000-0000-0000-000000000005', 'JAVASCRIPT', 'Thành thạo JavaScript cho phần giao diện', 1.0, 4),
    ('b5000000-0000-0000-0000-000000000005', 'a1000000-0000-0000-0000-000000000005', 'REACTJS', 'Xây dựng giao diện bằng ReactJS', 1.0, 5),
    ('b5000000-0000-0000-0000-000000000006', 'a1000000-0000-0000-0000-000000000005', 'REST_API', 'Thiết kế và tích hợp REST API giữa frontend và backend', 1.0, 6),
    ('b5000000-0000-0000-0000-000000000007', 'a1000000-0000-0000-0000-000000000005', 'GIT', 'Dùng Git đúng quy trình (nhánh, commit, pull request)', 1.0, 7);
