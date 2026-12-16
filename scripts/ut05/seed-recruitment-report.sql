-- Run only against a local development or verification database.
BEGIN;

INSERT INTO company.companies (id, name, tax_code, created_by) VALUES
('00000000-0000-0000-0000-0000000000a1', 'UT-05 Công ty A', '9050000001', '00000000-0000-0000-0001-000000000001'),
('00000000-0000-0000-0000-0000000000b2', 'UT-05 Công ty B', '9050000002', '00000000-0000-0000-0001-000000000001')
ON CONFLICT (id) DO NOTHING;

INSERT INTO company.company_hr (user_id, company_id) VALUES
('00000000-0000-0000-0001-000000000001', '00000000-0000-0000-0000-0000000000a1')
ON CONFLICT (user_id) DO NOTHING;

INSERT INTO company.jobs (id, company_id, title, status, created_by) VALUES
('05000000-0000-0000-0000-000000000001', '00000000-0000-0000-0000-0000000000a1', 'UT-05 Java Developer', 'APPROVED', '00000000-0000-0000-0001-000000000001'),
('05000000-0000-0000-0000-000000000002', '00000000-0000-0000-0000-0000000000b2', 'UT-05 Data Analyst', 'APPROVED', '00000000-0000-0000-0001-000000000001')
ON CONFLICT (id) DO NOTHING;

INSERT INTO profile.candidate_profiles (user_id, full_name, email, program, class_code, course_name, updated_at)
SELECT ('05000000-0000-0000-0001-' || lpad(n::text, 12, '0'))::uuid,
       'UT-05 Candidate ' || n, 'ut05-' || n || '@example.test', 'UT-05', 'UT05', CASE WHEN n % 2 = 1 THEN 'UT-05 Java' ELSE 'UT-05 Data' END, CURRENT_TIMESTAMP
FROM generate_series(1, 22) n
ON CONFLICT (user_id) DO NOTHING;

INSERT INTO company.job_views (id, job_id, user_id, viewed_at)
SELECT ('05000000-0000-0000-0002-' || lpad(n::text, 12, '0'))::uuid,
       CASE WHEN n <= 10 THEN '05000000-0000-0000-0000-000000000001'::uuid
            ELSE '05000000-0000-0000-0000-000000000002'::uuid END,
       CASE WHEN n <= 5 THEN ('05000000-0000-0000-0001-' || lpad(n::text, 12, '0'))::uuid END,
       TIMESTAMPTZ '2026-12-04 10:00+07' + n * INTERVAL '1 minute'
FROM generate_series(1, 12) n
ON CONFLICT (id) DO NOTHING;

INSERT INTO recruitment.applications (id, job_id, user_id, company_id, job_title, company_name, cv_id,
                                       cv_snapshot_url, status, created_at, updated_at)
SELECT ('05000000-0000-0000-0003-' || lpad(n::text, 12, '0'))::uuid, j.id,
       ('05000000-0000-0000-0001-' || lpad(users.user_no::text, 12, '0'))::uuid, j.company_id, j.title, c.name,
       '05000000-0000-0000-0004-000000000001', 'ut05-demo/cv.pdf',
       CASE WHEN n = 1 THEN 'OFFER' WHEN n IN (2, 3, 7, 8, 9, 10, 11) THEN 'INTERVIEW' ELSE 'SUBMITTED' END,
       CASE WHEN n <= 6 THEN TIMESTAMPTZ '2026-12-04 11:00+07'
            WHEN n <= 10 THEN TIMESTAMPTZ '2026-12-08 11:00+07'
            ELSE TIMESTAMPTZ '2026-12-14 11:00+07' END,
       TIMESTAMPTZ '2026-12-15 15:00+07'
FROM generate_series(1, 12) n
CROSS JOIN LATERAL (SELECT CASE WHEN n > 6 THEN n + 10 ELSE n END AS user_no) users
JOIN company.jobs j ON j.id = CASE WHEN n BETWEEN 7 AND 12 OR n = 6
    THEN '05000000-0000-0000-0000-000000000002'::uuid ELSE '05000000-0000-0000-0000-000000000001'::uuid END
JOIN company.companies c ON c.id = j.company_id
ON CONFLICT (id) DO NOTHING;

INSERT INTO recruitment.application_status_history (id, application_id, from_status, to_status, actor_id, created_at)
SELECT ('05000000-0000-0000-0005-' || lpad(events.id::text, 12, '0'))::uuid,
       ('05000000-0000-0000-0003-' || lpad(events.application_id::text, 12, '0'))::uuid,
       events.from_status, events.to_status, '00000000-0000-0000-0001-000000000001', events.moment
FROM (VALUES
    (1, 1, 'SCREENING', 'INTERVIEW', TIMESTAMPTZ '2026-12-05 09:00+07'),
    (2, 2, 'SCREENING', 'INTERVIEW', TIMESTAMPTZ '2026-12-05 10:00+07'),
    (3, 3, 'SCREENING', 'INTERVIEW', TIMESTAMPTZ '2026-12-05 11:00+07'),
    (4, 1, 'INTERVIEW', 'OFFER', TIMESTAMPTZ '2026-12-06 11:00+07'),
    (5, 1, 'INTERVIEW', 'OFFER', TIMESTAMPTZ '2026-12-14 15:00+07'),
    (7, 7, 'SCREENING', 'INTERVIEW', TIMESTAMPTZ '2026-12-14 15:00+07'),
    (8, 8, 'SCREENING', 'INTERVIEW', TIMESTAMPTZ '2026-12-14 15:00+07'),
    (9, 9, 'SCREENING', 'INTERVIEW', TIMESTAMPTZ '2026-12-14 15:00+07'),
    (10, 10, 'SCREENING', 'INTERVIEW', TIMESTAMPTZ '2026-12-14 15:00+07'),
    (11, 11, 'SCREENING', 'INTERVIEW', TIMESTAMPTZ '2026-12-15 23:59:59+07')
) AS events(id, application_id, from_status, to_status, moment)
ON CONFLICT (id) DO NOTHING;

COMMIT;
