-- Chỉ dùng cho dev/test. KHÔNG đưa vào db/migration, KHÔNG chạy trên môi trường thật.
-- DT-04: dữ liệu mẫu cho màn "Đào tạo bổ sung" (/staff/upskilling/**) của learning-service.
--
-- Cách chạy (Postgres của infra/compose.yaml):
--   docker compose --env-file .env -f infra/compose.yaml exec -T postgres psql -U postgres -d rikkei_jobs -v ON_ERROR_STOP=1 -f - < scripts/dt04/seed.sql
-- Thứ tự phụ thuộc: learning-service đã chạy migration V1 đến V6 (có V2 vị trí mẫu, V4 ánh xạ khoá học).
-- Script chỉ ghi vào schema learning, chỉ với UUID tiền tố d4000000 (ứng viên), d4100000 (lộ trình),
-- d4200000 (ghi danh). Idempotent: mỗi lần chạy xoá đúng các dòng của ứng viên d4000000-* rồi chèn lại,
-- nên chạy hai lần không lỗi và không nhân đôi. Không chép dữ liệu của mock; tên khoá học lấy theo lớp.
--
-- ======================= BẢNG SỐ KỲ VỌNG (tính tay từ dữ liệu bên dưới) =======================
-- Ứng viên d4000000-0000-0000-0000-0000000000NN (NN = 01..10), tất cả đều có ghi danh:
--   NN  lớp           mục tiêu hiện hành        ghi danh (khoá/trạng thái)                        thiếu (gap > 0)
--   01  JAVA-2026-01  JAVA_BACKEND_FRESHER (8)  JAVA-02 COMPLETED, SPRING-01 IN_PROGRESS (score NULL)  Spring Boot, SQL, REST API, Docker
--   02  JAVA-2026-01  JAVA_BACKEND_FRESHER (8)  SQL-01 ENROLLED, GIT-01 COMPLETED                      Spring Boot, SQL, Kiểm thử phần mềm
--   03  JAVA-2026-01  JAVA_BACKEND_FRESHER (8)  SPRING-01 IN_PROGRESS                                  Spring Boot, REST API, Git
--   04  JAVA-2026-01  JAVA_BACKEND_FRESHER (8)  JAVA-02 COMPLETED, SQL-01 COMPLETED                     Spring Boot, SQL
--   05  JAVA-2026-02  JAVA_BACKEND_FRESHER (8)  SPRING-01 ENROLLED                                     Spring Boot, REST API, Kiểm thử phần mềm
--   06  JAVA-2026-02  JAVA_BACKEND_FRESHER (8)  JAVA-02 IN_PROGRESS, DOCKER-01 ENROLLED, GIT-01 COMPLETED  Java, Lập trình hướng đối tượng
--   07  JAVA-2026-02  JAVA_BACKEND_FRESHER (8)  SQL-01 COMPLETED                                       SQL (có thêm gap_results của mục tiêu CŨ, phải bị bỏ qua)
--   08  FE-2026-01    FRONTEND_REACT_FRESHER (7) REACT-01 IN_PROGRESS                                  ReactJS, Clean code, JavaScript
--   09  FE-2026-01    FRONTEND_REACT_FRESHER (7) REACT-01 COMPLETED                                    ReactJS, Clean code
--   10  FE-2026-01    (chưa đặt mục tiêu)        GIT-01 COMPLETED                                      không có dòng gap_results nào
--   Người 01 còn có lộ trình ACTIVE 3 bước (Spring Boot DOING, SQL TODO, Docker TODO).
--   Người 06 có họ tên rất dài (80 ký tự).
--
-- GET /staff/upskilling/summary:
--   learningCount  = 6   (ứng viên có ít nhất một ghi danh ENROLLED/IN_PROGRESS: 01, 02, 03, 05, 06, 08)
--   completedCount = 4   (mọi ghi danh đều COMPLETED: 04, 07, 09, 10)
--   topMissingSkills (tối đa 5; giảm dần theo số ứng viên, đồng hạng theo tên không phân biệt hoa thường):
--     1. Spring Boot          5  (01, 02, 03, 04, 05)
--     2. SQL                  4  (01, 02, 04, 07)
--     3. REST API             3  (01, 03, 05)
--     4. Clean code           2  (08, 09)            \  đồng hạng 2 người với Kiểm thử phần mềm và ReactJS,
--     5. Kiểm thử phần mềm    2  (02, 05)            /  xếp theo tên: Clean code < Kiểm thử phần mềm < ReactJS
--     (ReactJS = 2 (08, 09) bị cắt khỏi top 5 do đồng hạng; Git, Docker, Java, OOP, JavaScript = 1 người mỗi kỹ năng.)
--     Dòng gap_results của mục tiêu cũ của người 07 (ReactJS gap 30, Clean code gap 20) KHÔNG được tính;
--     nếu bị tính thì ReactJS = 3 và Clean code = 3 và top 5 sẽ đổi. Tên kỹ năng lấy từ danh mục profile-service
--     (sau migration V4 của profile: skill 08 là "Clean code", skill 15 là "Kiểm thử phần mềm").
--   Tổng số kỹ năng thiếu khác nhau: 11 (Spring Boot, SQL, REST API, Kiểm thử phần mềm, Git, Docker, Java,
--     Lập trình hướng đối tượng, ReactJS, Clean code, JavaScript).
--
-- GET /staff/upskilling (danh sách, mặc định sắp theo họ tên): tổng 10 ứng viên.
--   Theo lớp:  JAVA-2026-01 = 4 (01-04); JAVA-2026-02 = 3 (05-07); FE-2026-01 = 3 (08-10).
--   Theo khoá: "Java Backend Fresher" = 7; "Frontend React" = 3.
--   Theo trạng thái ghi danh: ENROLLED = 3 (02, 05, 06); IN_PROGRESS = 4 (01, 03, 06, 08);
--     COMPLETED = 7 (01, 02, 04, 06, 07, 09, 10).
--   Theo kỹ năng thiếu (skillId): Spring Boot 5 người; SQL 4 người; ReactJS 2 người (08, 09), không có người 07.
-- readiness = (đạt*200 + tổng) / (2*tổng), chia nguyên, đạt = số dòng gap = 0 của mục tiêu hiện hành:
--   01: đạt 4/8 -> 50    02: 5/8 -> 63    03: 5/8 -> 63    04: 6/8 -> 75
--   05: 5/8 -> 63        06: 6/8 -> 75    07: 7/8 -> 88    08: 4/7 -> 57    09: 5/7 -> 71
--   10: chưa có mục tiêu -> target = null, readiness = null.
-- Số dòng sau khi nạp (lọc theo tiền tố d4000000): candidate_cohorts 10; enrollments 15; candidate_targets 9;
--   gap_results 72 (56 của 7 người Java + 14 của 2 người Frontend + 2 dòng mục tiêu cũ); learning_paths 1; learning_path_steps 3.
-- ================================================================================================

BEGIN;

-- Tiền điều kiện: migration learning V1-V6 đã chạy và seed mẫu (V2, V4) còn nguyên.
DO $$
BEGIN
    IF to_regclass('learning.candidate_cohorts') IS NULL
       OR to_regclass('learning.learning_paths') IS NULL
       OR to_regclass('learning.enrollments') IS NULL THEN
        RAISE EXCEPTION 'Chưa có bảng learning.*; hãy chạy learning-service (migration V1-V6) trước';
    END IF;
    IF (SELECT count(*) FROM learning.target_positions
        WHERE id IN ('00000000-0000-0000-0004-000000000001', '00000000-0000-0000-0004-000000000002')) <> 2 THEN
        RAISE EXCEPTION 'Thiếu vị trí mẫu JAVA_BACKEND_FRESHER / FRONTEND_REACT_FRESHER (migration V2)';
    END IF;
    IF (SELECT count(*) FROM learning.position_skills
        WHERE position_id = '00000000-0000-0000-0004-000000000001') <> 8
       OR (SELECT count(*) FROM learning.position_skills
           WHERE position_id = '00000000-0000-0000-0004-000000000002') <> 7 THEN
        RAISE EXCEPTION 'position_skills của hai vị trí mẫu không đủ 8 và 7 kỹ năng (migration V2)';
    END IF;
    IF (SELECT count(DISTINCT lms_course_id) FROM learning.skill_course_mappings
        WHERE lms_course_id IN ('LMS-C-JAVA-02', 'LMS-C-SQL-01', 'LMS-C-SPRING-01',
                                'LMS-C-REACT-01', 'LMS-C-GIT-01', 'LMS-C-DOCKER-01')) <> 6 THEN
        RAISE EXCEPTION 'Thiếu khoá học mẫu trong skill_course_mappings (migration V4)';
    END IF;
END $$;

-- Xoá đúng dữ liệu cũ của ứng viên d4000000-* (learning_path_steps xoá theo cascade).
DELETE FROM learning.learning_paths WHERE user_id::text LIKE 'd4000000-%';
DELETE FROM learning.gap_results WHERE user_id::text LIKE 'd4000000-%';
DELETE FROM learning.candidate_targets WHERE user_id::text LIKE 'd4000000-%';
DELETE FROM learning.enrollments WHERE user_id::text LIKE 'd4000000-%';
DELETE FROM learning.candidate_cohorts WHERE user_id::text LIKE 'd4000000-%';

-- Lớp và khoá của 10 ứng viên (họ tên là tên giả; người 06 có họ tên dài 80 ký tự).
INSERT INTO learning.candidate_cohorts (user_id, full_name, class_code, course_name, synced_at)
SELECT v.user_id::uuid, v.full_name, v.class_code, v.course_name, now()
FROM (VALUES
    ('d4000000-0000-0000-0000-000000000001', 'Lê Hoàng Minh Khôi',    'JAVA-2026-01', 'Java Backend Fresher'),
    ('d4000000-0000-0000-0000-000000000002', 'Phạm Ngọc Bảo Châu',    'JAVA-2026-01', 'Java Backend Fresher'),
    ('d4000000-0000-0000-0000-000000000003', 'Đặng Quốc Việt',        'JAVA-2026-01', 'Java Backend Fresher'),
    ('d4000000-0000-0000-0000-000000000004', 'Võ Thị Thanh Tâm',      'JAVA-2026-01', 'Java Backend Fresher'),
    ('d4000000-0000-0000-0000-000000000005', 'Bùi Anh Tuấn',          'JAVA-2026-02', 'Java Backend Fresher'),
    ('d4000000-0000-0000-0000-000000000006', 'Nguyễn Thị Phương Thảo Quỳnh Anh Hoàng Đặng Bích Ngọc Trần Minh Khuê Lê Hồng Ánh', 'JAVA-2026-02', 'Java Backend Fresher'),
    ('d4000000-0000-0000-0000-000000000007', 'Ngô Gia Hân',           'JAVA-2026-02', 'Java Backend Fresher'),
    ('d4000000-0000-0000-0000-000000000008', 'Trịnh Đức Long',        'FE-2026-01',   'Frontend React'),
    ('d4000000-0000-0000-0000-000000000009', 'Mai Khánh Linh',        'FE-2026-01',   'Frontend React'),
    ('d4000000-0000-0000-0000-000000000010', 'Hồ Tấn Phát',           'FE-2026-01',   'Frontend React')
) AS v(user_id, full_name, class_code, course_name);

-- Ghi danh: lms_course_id và skill_id khớp skill_course_mappings (V4). COMPLETED có completed_at và score;
-- ENROLLED/IN_PROGRESS không có completed_at. Người 01 có ghi danh IN_PROGRESS với score NULL.
INSERT INTO learning.enrollments (id, user_id, lms_course_id, skill_id, status, progress, score, enrolled_at, completed_at)
SELECT v.id::uuid, v.user_id::uuid, v.lms_course_id, v.skill_id::uuid, v.status, v.progress, v.score,
       now() - (v.enrolled_days || ' days')::interval,
       CASE WHEN v.status = 'COMPLETED' THEN now() - (v.completed_days || ' days')::interval END
FROM (VALUES
    ('d4200000-0000-0000-0000-000000000001', 'd4000000-0000-0000-0000-000000000001', 'LMS-C-JAVA-02',   '00000000-0000-0000-0001-000000000001', 'COMPLETED',   100, 85.00::numeric, 40, 10),
    ('d4200000-0000-0000-0000-000000000002', 'd4000000-0000-0000-0000-000000000001', 'LMS-C-SPRING-01', '00000000-0000-0000-0001-000000000002', 'IN_PROGRESS', 40,  NULL::numeric,  12, 0),
    ('d4200000-0000-0000-0000-000000000003', 'd4000000-0000-0000-0000-000000000002', 'LMS-C-SQL-01',    '00000000-0000-0000-0001-000000000003', 'ENROLLED',    0,   NULL::numeric,  3,  0),
    ('d4200000-0000-0000-0000-000000000004', 'd4000000-0000-0000-0000-000000000002', 'LMS-C-GIT-01',    '00000000-0000-0000-0001-000000000004', 'COMPLETED',   100, 72.00::numeric, 30, 8),
    ('d4200000-0000-0000-0000-000000000005', 'd4000000-0000-0000-0000-000000000003', 'LMS-C-SPRING-01', '00000000-0000-0000-0001-000000000005', 'IN_PROGRESS', 60,  55.00::numeric, 20, 0),
    ('d4200000-0000-0000-0000-000000000006', 'd4000000-0000-0000-0000-000000000004', 'LMS-C-JAVA-02',   '00000000-0000-0000-0001-000000000013', 'COMPLETED',   100, 90.00::numeric, 45, 15),
    ('d4200000-0000-0000-0000-000000000007', 'd4000000-0000-0000-0000-000000000004', 'LMS-C-SQL-01',    '00000000-0000-0000-0001-000000000003', 'COMPLETED',   100, 78.00::numeric, 35, 6),
    ('d4200000-0000-0000-0000-000000000008', 'd4000000-0000-0000-0000-000000000005', 'LMS-C-SPRING-01', '00000000-0000-0000-0001-000000000002', 'ENROLLED',    0,   NULL::numeric,  2,  0),
    ('d4200000-0000-0000-0000-000000000009', 'd4000000-0000-0000-0000-000000000006', 'LMS-C-JAVA-02',   '00000000-0000-0000-0001-000000000001', 'IN_PROGRESS', 25,  NULL::numeric,  9,  0),
    ('d4200000-0000-0000-0000-000000000010', 'd4000000-0000-0000-0000-000000000006', 'LMS-C-DOCKER-01', '00000000-0000-0000-0001-000000000011', 'ENROLLED',    0,   NULL::numeric,  4,  0),
    ('d4200000-0000-0000-0000-000000000011', 'd4000000-0000-0000-0000-000000000006', 'LMS-C-GIT-01',    '00000000-0000-0000-0001-000000000004', 'COMPLETED',   100, 66.00::numeric, 28, 7),
    ('d4200000-0000-0000-0000-000000000012', 'd4000000-0000-0000-0000-000000000007', 'LMS-C-SQL-01',    '00000000-0000-0000-0001-000000000003', 'COMPLETED',   100, 88.00::numeric, 33, 5),
    ('d4200000-0000-0000-0000-000000000013', 'd4000000-0000-0000-0000-000000000008', 'LMS-C-REACT-01',  '00000000-0000-0000-0001-000000000009', 'IN_PROGRESS', 50,  NULL::numeric,  14, 0),
    ('d4200000-0000-0000-0000-000000000014', 'd4000000-0000-0000-0000-000000000009', 'LMS-C-REACT-01',  '00000000-0000-0000-0001-000000000007', 'COMPLETED',   100, 80.00::numeric, 38, 9),
    ('d4200000-0000-0000-0000-000000000015', 'd4000000-0000-0000-0000-000000000010', 'LMS-C-GIT-01',    '00000000-0000-0000-0001-000000000004', 'COMPLETED',   100, 92.00::numeric, 25, 4)
) AS v(id, user_id, lms_course_id, skill_id, status, progress, score, enrolled_days, completed_days);

-- Mục tiêu hiện hành: người 10 cố ý không có dòng (trường hợp "chưa đặt mục tiêu").
INSERT INTO learning.candidate_targets (user_id, position_id, job_id, chosen_at)
SELECT v.user_id::uuid, v.position_id::uuid, NULL, now() - interval '20 days'
FROM (VALUES
    ('d4000000-0000-0000-0000-000000000001', '00000000-0000-0000-0004-000000000001'),
    ('d4000000-0000-0000-0000-000000000002', '00000000-0000-0000-0004-000000000001'),
    ('d4000000-0000-0000-0000-000000000003', '00000000-0000-0000-0004-000000000001'),
    ('d4000000-0000-0000-0000-000000000004', '00000000-0000-0000-0004-000000000001'),
    ('d4000000-0000-0000-0000-000000000005', '00000000-0000-0000-0004-000000000001'),
    ('d4000000-0000-0000-0000-000000000006', '00000000-0000-0000-0004-000000000001'),
    ('d4000000-0000-0000-0000-000000000007', '00000000-0000-0000-0004-000000000001'),
    ('d4000000-0000-0000-0000-000000000008', '00000000-0000-0000-0004-000000000002'),
    ('d4000000-0000-0000-0000-000000000009', '00000000-0000-0000-0004-000000000002')
) AS v(user_id, position_id);

-- Kết quả khoảng thiếu của mục tiêu HIỆN HÀNH: mọi kỹ năng của vị trí, gap = 0 (đạt) trừ các kỹ năng liệt kê ở miss.
-- Kỹ năng đạt có current = min_score + 5; kỹ năng thiếu có current = min_score - gap.
INSERT INTO learning.gap_results (user_id, target_type, target_id, skill_id, mandatory, required, "current", gap, computed_at)
SELECT t.user_id, 'POSITION', t.position_id, ps.skill_id, ps.mandatory, ps.min_score,
       CASE WHEN m.gap IS NULL THEN ps.min_score + 5 ELSE ps.min_score - m.gap END,
       COALESCE(m.gap, 0),
       now() - interval '2 days'
FROM learning.candidate_targets t
JOIN learning.position_skills ps ON ps.position_id = t.position_id
LEFT JOIN (VALUES
    -- 01: Spring Boot, SQL, REST API, Docker
    ('d4000000-0000-0000-0000-000000000001', '00000000-0000-0000-0001-000000000002', 25),
    ('d4000000-0000-0000-0000-000000000001', '00000000-0000-0000-0001-000000000003', 15),
    ('d4000000-0000-0000-0000-000000000001', '00000000-0000-0000-0001-000000000005', 20),
    ('d4000000-0000-0000-0000-000000000001', '00000000-0000-0000-0001-000000000011', 10),
    -- 02: Spring Boot, SQL, Kiểm thử phần mềm
    ('d4000000-0000-0000-0000-000000000002', '00000000-0000-0000-0001-000000000002', 20),
    ('d4000000-0000-0000-0000-000000000002', '00000000-0000-0000-0001-000000000003', 30),
    ('d4000000-0000-0000-0000-000000000002', '00000000-0000-0000-0001-000000000015', 15),
    -- 03: Spring Boot, REST API, Git
    ('d4000000-0000-0000-0000-000000000003', '00000000-0000-0000-0001-000000000002', 35),
    ('d4000000-0000-0000-0000-000000000003', '00000000-0000-0000-0001-000000000005', 10),
    ('d4000000-0000-0000-0000-000000000003', '00000000-0000-0000-0001-000000000004', 25),
    -- 04: Spring Boot, SQL
    ('d4000000-0000-0000-0000-000000000004', '00000000-0000-0000-0001-000000000002', 5),
    ('d4000000-0000-0000-0000-000000000004', '00000000-0000-0000-0001-000000000003', 10),
    -- 05: Spring Boot, REST API, Kiểm thử phần mềm
    ('d4000000-0000-0000-0000-000000000005', '00000000-0000-0000-0001-000000000002', 40),
    ('d4000000-0000-0000-0000-000000000005', '00000000-0000-0000-0001-000000000005', 30),
    ('d4000000-0000-0000-0000-000000000005', '00000000-0000-0000-0001-000000000015', 20),
    -- 06: Java, Lập trình hướng đối tượng
    ('d4000000-0000-0000-0000-000000000006', '00000000-0000-0000-0001-000000000001', 30),
    ('d4000000-0000-0000-0000-000000000006', '00000000-0000-0000-0001-000000000013', 15),
    -- 07: SQL
    ('d4000000-0000-0000-0000-000000000007', '00000000-0000-0000-0001-000000000003', 12),
    -- 08: ReactJS, Clean code, JavaScript
    ('d4000000-0000-0000-0000-000000000008', '00000000-0000-0000-0001-000000000009', 35),
    ('d4000000-0000-0000-0000-000000000008', '00000000-0000-0000-0001-000000000008', 20),
    ('d4000000-0000-0000-0000-000000000008', '00000000-0000-0000-0001-000000000007', 25),
    -- 09: ReactJS, Clean code
    ('d4000000-0000-0000-0000-000000000009', '00000000-0000-0000-0001-000000000009', 15),
    ('d4000000-0000-0000-0000-000000000009', '00000000-0000-0000-0001-000000000008', 10)
) AS m(user_id, skill_id, gap)
    ON m.user_id::uuid = t.user_id AND m.skill_id::uuid = ps.skill_id
WHERE t.user_id::text LIKE 'd4000000-%';

-- Ảnh chụp của mục tiêu CŨ (Frontend) của người 07, hiện đã đổi sang Java: có gap > 0 nhưng phải bị bỏ qua.
INSERT INTO learning.gap_results (user_id, target_type, target_id, skill_id, mandatory, required, "current", gap, computed_at)
VALUES
    ('d4000000-0000-0000-0000-000000000007', 'POSITION', '00000000-0000-0000-0004-000000000002',
     '00000000-0000-0000-0001-000000000009', TRUE, 65, 35, 30, now() - interval '30 days'),
    ('d4000000-0000-0000-0000-000000000007', 'POSITION', '00000000-0000-0000-0004-000000000002',
     '00000000-0000-0000-0001-000000000008', TRUE, 50, 30, 20, now() - interval '30 days');

-- Lộ trình ACTIVE của người 01 (3 bước) để kiểm ngăn kéo lộ trình; các người khác không có lộ trình.
INSERT INTO learning.learning_paths (id, user_id, target_type, target_id, readiness_at_start, status, created_at, archived_at, active_user_id)
VALUES ('d4100000-0000-0000-0000-000000000001', 'd4000000-0000-0000-0000-000000000001', 'POSITION',
        '00000000-0000-0000-0004-000000000001', 38, 'ACTIVE', now() - interval '10 days', NULL,
        'd4000000-0000-0000-0000-000000000001');

INSERT INTO learning.learning_path_steps (path_id, step_order, skill_id, lms_course_id, mandatory, status, done_at)
VALUES
    ('d4100000-0000-0000-0000-000000000001', 1, '00000000-0000-0000-0001-000000000002', 'LMS-C-SPRING-01', TRUE,  'DOING', NULL),
    ('d4100000-0000-0000-0000-000000000001', 2, '00000000-0000-0000-0001-000000000003', 'LMS-C-SQL-01',    TRUE,  'TODO',  NULL),
    ('d4100000-0000-0000-0000-000000000001', 3, '00000000-0000-0000-0001-000000000011', 'LMS-C-DOCKER-01', FALSE, 'TODO',  NULL);

COMMIT;
