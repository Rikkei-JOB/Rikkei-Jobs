-- NT-16: dữ liệu đo hiệu năng tìm ứng viên (DN-03).
--   1.000 ứng viên PUBLIC (đã đồng ý công khai), mỗi người 5–15 kỹ năng có điểm xác thực ngẫu nhiên.
--   50 JD đã duyệt của "Công ty A" (hr1@rikkeijobs.test), mỗi JD 3–8 kỹ năng yêu cầu.
-- Chạy lại được: id sinh từ md5 và setseed cố định nên lần nào cũng ra cùng một bộ; bộ cũ bị xoá trước khi tạo.
-- Chỉ đụng vào dữ liệu seed (email @nt16.seed.rikkeijobs.test, JD có id md5('nt16-job-…')).
-- Chạy:  docker exec -i rikkei-postgres psql -U postgres -d rikkei_jobs -v ON_ERROR_STOP=1 < scripts/nt16/seed.sql

BEGIN;

SELECT setseed(0.16);

-- ---------- Xoá bộ seed cũ ----------
CREATE TEMP TABLE nt16_users ON COMMIT DROP AS
SELECT md5('nt16-candidate-' || i)::uuid AS id, i FROM generate_series(1, 1000) AS i;
CREATE TEMP TABLE nt16_jobs ON COMMIT DROP AS
SELECT md5('nt16-job-' || i)::uuid AS id, i FROM generate_series(1, 50) AS i;

DELETE FROM company.match_scores WHERE job_id IN (SELECT id FROM nt16_jobs) OR user_id IN (SELECT id FROM nt16_users);
DELETE FROM company.shortlists WHERE job_id IN (SELECT id FROM nt16_jobs) OR user_id IN (SELECT id FROM nt16_users);
DELETE FROM company.job_skills WHERE job_id IN (SELECT id FROM nt16_jobs);
DELETE FROM company.jobs WHERE id IN (SELECT id FROM nt16_jobs);
DELETE FROM profile.skill_scores WHERE user_id IN (SELECT id FROM nt16_users);
DELETE FROM profile.candidate_profiles WHERE user_id IN (SELECT id FROM nt16_users);
DELETE FROM public.users WHERE id IN (SELECT id FROM nt16_users);

-- ---------- 1.000 ứng viên ----------
CREATE TEMP TABLE nt16_names ON COMMIT DROP AS
SELECT ARRAY['Nguyễn','Trần','Lê','Phạm','Hoàng','Huỳnh','Phan','Vũ','Võ','Đặng','Bùi','Đỗ','Hồ','Ngô','Dương'] AS last_names,
       ARRAY['Văn','Thị','Minh','Quốc','Thu','Gia','Đức','Ngọc','Hữu','Thanh'] AS middle_names,
       ARRAY['An','Bình','Chi','Dũng','Giang','Hà','Hải','Hạnh','Hiếu','Hoa','Hùng','Khánh','Lan','Linh','Long',
             'Mai','Nam','Ngân','Phong','Phúc','Quân','Quỳnh','Sơn','Tâm','Thảo','Trang','Trung','Tú','Việt','Yến'] AS first_names,
       ARRAY['Lập trình viên Java Backend','Lập trình viên Frontend ReactJS','Kỹ sư DevOps','Lập trình viên Fullstack',
             'Kiểm thử phần mềm','Lập trình viên Mobile','Kỹ sư dữ liệu','Thực tập sinh phần mềm'] AS headlines,
       ARRAY['Java Backend','Frontend ReactJS','DevOps','Fullstack JavaScript','Kiểm thử phần mềm'] AS programs;

INSERT INTO public.users (id, email, password_hash, full_name, role, lms_user_id, company_id,
                          must_change_password, failed_login_count, status, created_at)
SELECT u.id,
       format('nt16.ungvien.%s@nt16.seed.rikkeijobs.test', lpad(u.i::text, 4, '0')),
       NULL,
       n.last_names[1 + (u.i % array_length(n.last_names, 1))] || ' '
           || n.middle_names[1 + ((u.i / 7) % array_length(n.middle_names, 1))] || ' '
           || n.first_names[1 + ((u.i * 13) % array_length(n.first_names, 1))],
       'CANDIDATE',
       format('nt16-sv-%s', lpad(u.i::text, 4, '0')),
       NULL, FALSE, 0, 'ACTIVE', now()
FROM nt16_users u CROSS JOIN nt16_names n;

INSERT INTO profile.candidate_profiles (user_id, full_name, email, headline, program, class_code, course_name,
                                        visibility, consent_at, updated_at)
SELECT u.id, usr.full_name, usr.email,
       n.headlines[1 + ((u.i * 3) % array_length(n.headlines, 1))],
       n.programs[1 + (u.i % array_length(n.programs, 1))],
       format('NT16-%s', lpad((1 + u.i % 20)::text, 2, '0')),
       format('Khoá %s', 10 + u.i % 6),
       'PUBLIC', now(), now()
FROM nt16_users u
JOIN public.users usr ON usr.id = u.id
CROSS JOIN nt16_names n;

-- Mỗi người 5–15 kỹ năng khác nhau trong danh mục đang bật, điểm xác thực 20–100.
INSERT INTO profile.skill_scores (user_id, skill_id, verified_score, level, updated_at)
SELECT picked.user_id, picked.skill_id, picked.score,
       CASE WHEN picked.score < 40 THEN 'BASIC' WHEN picked.score < 70 THEN 'FAIR'
            WHEN picked.score < 85 THEN 'GOOD' ELSE 'EXCELLENT' END,
       now()
FROM (
    SELECT u.id AS user_id, s.id AS skill_id, round((20 + random() * 80)::numeric, 2) AS score,
           row_number() OVER (PARTITION BY u.id ORDER BY random()) AS rn,
           5 + (abs(hashtext(u.id::text)) % 11) AS wanted
    FROM nt16_users u
    CROSS JOIN profile.skills s
    WHERE coalesce((to_jsonb(s) ->> 'active')::boolean, TRUE)  -- skills.active có từ NT-12
) picked
WHERE picked.rn <= picked.wanted;

-- ---------- 50 JD đã duyệt của Công ty A ----------
INSERT INTO company.jobs (id, company_id, title, position, level, type, quantity, city, work_mode,
                          salary_min, salary_max, description, requirements, deadline, status,
                          reviewed_at, created_by, created_at, updated_at)
SELECT j.id,
       hr.company_id,
       format('%s %s (NT-16 #%s)',
              CASE WHEN j.i % 3 = 1 THEN 'Thực tập sinh'
                   ELSE (ARRAY['Lập trình viên','Kỹ sư','Chuyên viên'])[1 + j.i % 4 % 3] END,
              (ARRAY['Java Backend','ReactJS','DevOps','Fullstack','Kiểm thử','Mobile','Dữ liệu'])[1 + j.i % 7],
              j.i),
       (ARRAY['Backend','Frontend','DevOps','Fullstack','QA','Mobile','Data'])[1 + j.i % 7],
       CASE WHEN j.i % 3 = 1 THEN 'INTERN'
            ELSE (ARRAY['FRESHER','JUNIOR','MIDDLE','SENIOR'])[1 + j.i % 4] END,
       (ARRAY['FULLTIME','INTERNSHIP','PARTTIME'])[1 + j.i % 3],
       1 + j.i % 5,
       (ARRAY['Hà Nội','Đà Nẵng','TP. Hồ Chí Minh'])[1 + j.i % 3],
       (ARRAY['ONSITE','HYBRID','REMOTE'])[1 + j.i % 3],
       8000000 + (j.i % 10) * 1000000, 15000000 + (j.i % 10) * 2000000,
       'JD dữ liệu mẫu NT-16 để đo hiệu năng tìm ứng viên.',
       'Kỹ năng theo danh sách yêu cầu.',
       current_date + 60, 'APPROVED', now(), hr.id, now(), now()
FROM nt16_jobs j
CROSS JOIN (SELECT id, company_id FROM public.users WHERE email = 'hr1@rikkeijobs.test') hr;

-- Mỗi JD 3–8 kỹ năng, khoảng 60% là bắt buộc, điểm tối thiểu 50–80.
INSERT INTO company.job_skills (job_id, skill_id, required, min_score)
SELECT picked.job_id, picked.skill_id, picked.required, picked.min_score
FROM (
    SELECT j.id AS job_id, s.id AS skill_id, random() < 0.6 AS required,
           50 + (floor(random() * 7) * 5)::int AS min_score,
           row_number() OVER (PARTITION BY j.id ORDER BY random()) AS rn,
           3 + (abs(hashtext(j.id::text)) % 6) AS wanted
    FROM nt16_jobs j
    CROSS JOIN profile.skills s
    WHERE coalesce((to_jsonb(s) ->> 'active')::boolean, TRUE)  -- skills.active có từ NT-12
) picked
WHERE picked.rn <= picked.wanted;

-- Mỗi JD có ít nhất một kỹ năng bắt buộc để điểm khớp có ý nghĩa.
UPDATE company.job_skills js SET required = TRUE
WHERE js.job_id IN (SELECT id FROM nt16_jobs)
  AND NOT EXISTS (SELECT 1 FROM company.job_skills o WHERE o.job_id = js.job_id AND o.required)
  AND js.skill_id = (SELECT min(skill_id::text)::uuid FROM company.job_skills m WHERE m.job_id = js.job_id);

COMMIT;

-- Cập nhật thống kê để EXPLAIN phản ánh đúng lượng dữ liệu mới.
ANALYZE public.users;
ANALYZE profile.candidate_profiles;
ANALYZE profile.skill_scores;
ANALYZE company.jobs;
ANALYZE company.job_skills;
ANALYZE company.match_scores;

-- Kết quả
SELECT 'ứng viên PUBLIC (seed)' AS muc, count(*) AS so_luong FROM profile.public_candidate_ids
WHERE user_id IN (SELECT md5('nt16-candidate-' || i)::uuid FROM generate_series(1, 1000) i)
UNION ALL
SELECT 'kỹ năng của ứng viên (seed)', count(*) FROM profile.skill_scores
WHERE user_id IN (SELECT md5('nt16-candidate-' || i)::uuid FROM generate_series(1, 1000) i)
UNION ALL
SELECT 'JD đã duyệt (seed)', count(*) FROM company.jobs
WHERE id IN (SELECT md5('nt16-job-' || i)::uuid FROM generate_series(1, 50) i) AND status = 'APPROVED'
UNION ALL
SELECT 'kỹ năng yêu cầu của JD (seed)', count(*) FROM company.job_skills
WHERE job_id IN (SELECT md5('nt16-job-' || i)::uuid FROM generate_series(1, 50) i);
