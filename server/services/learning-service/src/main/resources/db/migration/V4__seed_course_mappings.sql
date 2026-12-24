-- DT-02: dữ liệu mẫu (sample) cho ánh xạ kỹ năng -> khoá học LMS (skill_course_mappings).
-- Đây là dữ liệu mẫu phục vụ gợi ý khoá học; có thể chỉnh theo thực tế đào tạo.
-- course_name chỉ là tên DỰ PHÒNG HIỂN THỊ khi mock LMS không trả lời; các mã LMS-C-* là id
-- khoá học đã biết, viết trực tiếp (không chép fixture của mock). skill_id là id danh mục kỹ năng
-- của profile-service nên không FK chéo service. Flyway tự đặt default schema (learning) nên không
-- ghi tên schema trong file này; Flyway chạy migration này đúng một lần nên dùng INSERT thường.

-- 10 ánh xạ kỹ năng -> khoá học; mỗi dòng là một kỹ năng riêng (ràng buộc UNIQUE skill_id, lms_course_id).
INSERT INTO skill_course_mappings (id, skill_id, lms_course_id, course_name, lesson_hint, level_from, level_to) VALUES
    (CAST('00000000-0000-0000-0005-000000000001' AS UUID), CAST('00000000-0000-0000-0001-000000000001' AS UUID), 'LMS-C-JAVA-02',   'Java nâng cao',          'Ôn cú pháp Java cơ bản, kiểu dữ liệu và vòng lặp trước khi học phần nâng cao.',        'BASIC', 'GOOD'),  -- JAVA
    (CAST('00000000-0000-0000-0005-000000000002' AS UUID), CAST('00000000-0000-0000-0001-000000000013' AS UUID), 'LMS-C-JAVA-02',   'Java nâng cao',          'Ôn kế thừa, đa hình và interface trước khi học phần Stream.',                         'BASIC', 'GOOD'),  -- OOP
    (CAST('00000000-0000-0000-0005-000000000003' AS UUID), CAST('00000000-0000-0000-0001-000000000003' AS UUID), 'LMS-C-SQL-01',    'SQL thực hành',          'Ôn câu lệnh SELECT, JOIN và GROUP BY trước khi làm bài thực hành truy vấn.',          'BASIC', 'FAIR'),  -- SQL
    (CAST('00000000-0000-0000-0005-000000000004' AS UUID), CAST('00000000-0000-0000-0001-000000000002' AS UUID), 'LMS-C-SPRING-01', 'Spring Boot từ cơ bản',  'Ôn dependency injection và annotation cơ bản trước khi dựng ứng dụng Spring Boot.',  'BASIC', 'FAIR'),  -- SPRING_BOOT
    (CAST('00000000-0000-0000-0005-000000000005' AS UUID), CAST('00000000-0000-0000-0001-000000000005' AS UUID), 'LMS-C-SPRING-01', 'Spring Boot từ cơ bản',  'Ôn phương thức HTTP, mã trạng thái và JSON trước khi thiết kế REST API.',             'BASIC', 'FAIR'),  -- REST_API
    (CAST('00000000-0000-0000-0005-000000000006' AS UUID), CAST('00000000-0000-0000-0001-000000000009' AS UUID), 'LMS-C-REACT-01',  'ReactJS cơ bản',         'Ôn component, props và state trước khi học hook trong ReactJS.',                      'BASIC', 'FAIR'),  -- REACTJS
    (CAST('00000000-0000-0000-0005-000000000007' AS UUID), CAST('00000000-0000-0000-0001-000000000007' AS UUID), 'LMS-C-REACT-01',  'ReactJS cơ bản',         'Ôn biến, hàm và thao tác DOM trước khi học JavaScript bất đồng bộ.',                  'BASIC', 'FAIR'),  -- JAVASCRIPT
    (CAST('00000000-0000-0000-0005-000000000008' AS UUID), CAST('00000000-0000-0000-0001-000000000004' AS UUID), 'LMS-C-GIT-01',    'Git cho người mới',      'Ôn commit, branch và merge trước khi thực hành quy trình Git theo nhóm.',             'BASIC', 'FAIR'),  -- GIT
    (CAST('00000000-0000-0000-0005-000000000009' AS UUID), CAST('00000000-0000-0000-0001-000000000011' AS UUID), 'LMS-C-DOCKER-01', 'Docker căn bản',         'Ôn khái niệm image, container và Dockerfile trước khi đóng gói ứng dụng.',            'BASIC', 'FAIR'),  -- DOCKER
    (CAST('00000000-0000-0000-0005-000000000010' AS UUID), CAST('00000000-0000-0000-0001-000000000012' AS UUID), 'LMS-C-DOCKER-01', 'Docker căn bản',         'Ôn lệnh quản lý file và phân quyền trên Linux trước khi dùng Docker CLI.',            'BASIC', 'FAIR');  -- LINUX
