-- Chỉ dùng cho dev/test. Cần tài khoản demo của identity/company và migration của assessment (V8), profile, recruitment.
-- mentor1 có 2 thực tập sinh ở 2 đợt và 1 vòng phỏng vấn; dữ liệu của mentor2 để kiểm mentor1 không nhìn thấy.
BEGIN;
DO $$ BEGIN
  IF (SELECT count(*) FROM public.users WHERE email IN
      ('candidate1@rikkeijobs.test','candidate2@rikkeijobs.test','candidate3@rikkeijobs.test','mentor1@rikkeijobs.test','hr1@rikkeijobs.test')) <> 5 THEN
    RAISE EXCEPTION 'Run identity/company dev seed first';
  END IF;
END $$;

-- Thực tập sinh theo mentor (TT-01).
INSERT INTO profile.internships (id,user_id,batch_id,batch_name,group_name,topic_name,topic_code,mentor_email,start_date,end_date,synced_at)
SELECT fixture.id::uuid,u.id,fixture.batch,fixture.batch_name,'Nhóm DG-04',fixture.topic,'JAVA_BACKEND',fixture.mentor,
 fixture.start_date::date,fixture.end_date::date,CURRENT_TIMESTAMP
FROM (VALUES
 ('86000000-0000-0000-0000-000000000001','candidate1@rikkeijobs.test','IOC-JB-2026-09','IOC Java Backend 09/2026','Cổng quản lý tuyển dụng','mentor1@rikkeijobs.test','2026-09-07','2026-12-30'),
 ('86000000-0000-0000-0000-000000000002','candidate2@rikkeijobs.test','IOC-JB-2026-12','IOC Java Backend 12/2026','Theo dõi tiến độ thực tập','mentor1@rikkeijobs.test','2026-12-01','2027-02-28'),
 ('86000000-0000-0000-0000-000000000003','candidate3@rikkeijobs.test','IOC-JB-2026-12','IOC Java Backend 12/2026','Báo cáo kết quả đào tạo','mentor2@rikkeijobs.test','2026-12-01','2027-02-28')
) fixture(id,email,batch,batch_name,topic,mentor,start_date,end_date)
JOIN public.users u ON u.email=fixture.email
ON CONFLICT (user_id,batch_id) DO NOTHING;

INSERT INTO profile.internship_tasks (id,internship_id,external_task_id,title,accepted_score,accepted_at)
SELECT fixture.id::uuid,i.id,fixture.external_id,fixture.title,fixture.score,fixture.accepted_at::timestamptz
FROM (VALUES
 ('86100000-0000-0000-0000-000000000001','86000000-0000-0000-0000-000000000001','DG04-1','API quản lý tin tuyển dụng',8.5,'2026-10-12T17:00:00+07:00'),
 ('86100000-0000-0000-0000-000000000002','86000000-0000-0000-0000-000000000001','DG04-2','Báo cáo ứng tuyển theo tuần',9,'2026-11-20T17:00:00+07:00'),
 ('86100000-0000-0000-0000-000000000003','86000000-0000-0000-0000-000000000002','DG04-3','Màn theo dõi task thực tập',7.5,'2026-12-10T17:00:00+07:00')
) fixture(id,internship_id,external_id,title,score,accepted_at)
JOIN profile.internships i ON i.id=fixture.internship_id::uuid
ON CONFLICT DO NOTHING;

-- Đợt 09 có mẫu phiếu mặc định; đợt 12 để trống nên mentor phải chọn mẫu khi bắt đầu.
INSERT INTO assessment.internship_batch_links (evaluation_batch_id,pm_batch_id,template_id)
VALUES ('86200000-0000-0000-0000-000000000001','IOC-JB-2026-09','a1000000-0000-0000-0000-000000000001')
ON CONFLICT (pm_batch_id) DO UPDATE SET template_id=COALESCE(internship_batch_links.template_id,EXCLUDED.template_id);

-- Vòng phỏng vấn theo người được mời (UT-02).
INSERT INTO company.jobs (id,company_id,title,position,level,type,quantity,city,work_mode,status,created_by,preferred_batch,duration_weeks)
SELECT '86300000-0000-0000-0000-000000000001',h.company_id,'DG-04 — Java Developer','Developer','INTERN','INTERNSHIP',2,'Hà Nội','HYBRID','APPROVED',u.id,'IOC-JB-2026-12',12
FROM public.users u JOIN company.company_hr h ON h.user_id=u.id WHERE u.email='hr1@rikkeijobs.test'
ON CONFLICT (id) DO NOTHING;
INSERT INTO recruitment.applications (id,job_id,user_id,company_id,job_title,company_name,cv_id,cv_snapshot_url,status,created_at,updated_at)
SELECT fixture.id::uuid,j.id,u.id,j.company_id,j.title,c.name,'86400000-0000-0000-0000-0000000000ff','/dg04-demo/cv-not-used.pdf','INTERVIEW',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP
FROM (VALUES
 ('86400000-0000-0000-0000-000000000001','candidate3@rikkeijobs.test'),
 ('86400000-0000-0000-0000-000000000002','candidate2@rikkeijobs.test')
) fixture(id,email)
JOIN public.users u ON u.email=fixture.email
JOIN company.jobs j ON j.id='86300000-0000-0000-0000-000000000001' JOIN company.companies c ON c.id=j.company_id
ON CONFLICT DO NOTHING;
INSERT INTO recruitment.interview_rounds (id,application_id,round_no,name,interviewer_email,scheduled_at,result,created_at)
SELECT fixture.id::uuid,a.id,1,'Kỹ thuật',fixture.mentor,fixture.scheduled_at::timestamptz,'PENDING',CURRENT_TIMESTAMP
FROM (VALUES
 ('86500000-0000-0000-0000-000000000001','86400000-0000-0000-0000-000000000001','mentor1@rikkeijobs.test','2026-12-18T09:00:00+07:00'),
 ('86500000-0000-0000-0000-000000000002','86400000-0000-0000-0000-000000000002','mentor2@rikkeijobs.test','2026-12-19T09:00:00+07:00')
) fixture(id,application_id,mentor,scheduled_at)
JOIN recruitment.applications a ON a.id=fixture.application_id::uuid
ON CONFLICT DO NOTHING;
COMMIT;
