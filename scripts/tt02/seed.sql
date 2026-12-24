-- Dev/test only. Requires identity/company demo accounts and TT-02 migrations.
BEGIN;
DO $$ BEGIN
  IF (SELECT count(*) FROM public.users WHERE email IN ('candidate1@rikkeijobs.test','candidate2@rikkeijobs.test','candidate3@rikkeijobs.test','hr1@rikkeijobs.test','hr2@rikkeijobs.test')) <> 5 THEN
    RAISE EXCEPTION 'Run identity/company dev seed first';
  END IF;
END $$;
INSERT INTO company.jobs (id,company_id,title,position,level,type,quantity,city,work_mode,status,created_by,preferred_batch,duration_weeks)
SELECT fixture.id::uuid,h.company_id,fixture.title,'Developer','INTERN','INTERNSHIP',3,'Hà Nội','HYBRID','APPROVED',u.id,fixture.batch,12
FROM (VALUES
 ('82000000-0000-0000-0000-000000000001','hr1@rikkeijobs.test','TT-02 — Java Internship A','IOC-JB-2026-09'),
 ('82000000-0000-0000-0000-000000000002','hr2@rikkeijobs.test','TT-02 — Java Internship B','IOC-JB-2026-12')
) fixture(id,email,title,batch)
JOIN public.users u ON u.email=fixture.email JOIN company.company_hr h ON h.user_id=u.id
ON CONFLICT(id) DO NOTHING;
INSERT INTO recruitment.applications (id,job_id,user_id,company_id,job_title,company_name,cv_id,cv_snapshot_url,status,created_at,updated_at)
SELECT fixture.id::uuid,j.id,u.id,j.company_id,j.title,c.name,'84000000-0000-0000-0000-000000000001'::uuid,
 '/tt02-demo/cv-not-used-by-placement.pdf',fixture.status,CURRENT_TIMESTAMP,CURRENT_TIMESTAMP
FROM (VALUES
 ('83000000-0000-0000-0000-000000000001','82000000-0000-0000-0000-000000000001','candidate1@rikkeijobs.test','HIRED'),
 ('83000000-0000-0000-0000-000000000002','82000000-0000-0000-0000-000000000001','candidate2@rikkeijobs.test','HIRED'),
 ('83000000-0000-0000-0000-000000000003','82000000-0000-0000-0000-000000000002','candidate3@rikkeijobs.test','HIRED'),
 ('83000000-0000-0000-0000-000000000004','82000000-0000-0000-0000-000000000001','candidate3@rikkeijobs.test','OFFER')
) fixture(id,job,email,status)
JOIN public.users u ON u.email=fixture.email JOIN company.jobs j ON j.id=fixture.job::uuid JOIN company.companies c ON c.id=j.company_id
ON CONFLICT(id) DO NOTHING;
COMMIT;
SELECT a.id,a.job_id,a.user_id,u.email,a.status FROM recruitment.applications a JOIN public.users u ON u.id=a.user_id
WHERE a.id IN ('83000000-0000-0000-0000-000000000001','83000000-0000-0000-0000-000000000002','83000000-0000-0000-0000-000000000003','83000000-0000-0000-0000-000000000004') ORDER BY a.id;
