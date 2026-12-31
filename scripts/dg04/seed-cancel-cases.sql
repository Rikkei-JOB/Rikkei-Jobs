-- Chỉ dùng cho dev/test: 2 phiếu của mentor1 để thử Hủy bản nháp / Hủy đánh giá (DG-04).
-- Chỉ thêm dòng còn thiếu, không ghi đè dữ liệu đang có. Chạy lại được.
-- lms-pm (mock) phải có phân công tương ứng, xem lệnh ở cuối file.
BEGIN;
DO $$ BEGIN
  IF (SELECT count(*) FROM public.users WHERE email IN
      ('candidate2@rikkeijobs.test','candidate3@rikkeijobs.test','mentor1@rikkeijobs.test')) <> 3 THEN
    RAISE EXCEPTION 'Run identity dev seed first';
  END IF;
END $$;

-- candidate2: TODO, còn hạn, đợt chưa có ánh xạ và chưa có mẫu. candidate3: DRAFT, quá hạn.
INSERT INTO profile.internships (id,user_id,batch_id,batch_name,group_name,topic_name,topic_code,mentor_email,start_date,end_date,synced_at)
SELECT f.id::uuid,u.id,f.batch,f.batch_name,'Nhóm DG-04',f.topic,'JAVA_BACKEND','mentor1@rikkeijobs.test',f.start_date::date,f.end_date::date,CURRENT_TIMESTAMP
FROM (VALUES
 ('86000000-0000-0000-0000-000000000011','candidate2@rikkeijobs.test','IOC-JB-2026-12','IOC Java Backend 12/2026','Theo dõi tiến độ thực tập','2026-12-01','2027-02-28'),
 ('86000000-0000-0000-0000-000000000012','candidate3@rikkeijobs.test','IOC-JB-2026-09','IOC Java Backend 09/2026','Báo cáo kết quả đào tạo','2026-09-07','2026-10-30')
) f(id,email,batch,batch_name,topic,start_date,end_date)
JOIN public.users u ON u.email=f.email
-- Đồng bộ từ mock xoá trống ngày và đề tài; chạy lại file này điền lại đúng các ô trống đó.
ON CONFLICT (user_id,batch_id) DO UPDATE SET
 topic_name=COALESCE(internships.topic_name,EXCLUDED.topic_name),
 start_date=COALESCE(internships.start_date,EXCLUDED.start_date),
 end_date=COALESCE(internships.end_date,EXCLUDED.end_date);

INSERT INTO assessment.internship_batch_links (evaluation_batch_id,pm_batch_id)
VALUES ('86200000-0000-0000-0000-000000000001','IOC-JB-2026-09') ON CONFLICT DO NOTHING;

INSERT INTO assessment.evaluations (id,template_id,user_id,mentor_id,context,batch_id,internship_batch_key,status,overall_comment,created_at,updated_at)
SELECT '86600000-0000-0000-0000-000000000001','a1000000-0000-0000-0000-000000000001',c.id,m.id,'INTERNSHIP',
 b.evaluation_batch_id,b.evaluation_batch_id,'DRAFT','Nhận xét nháp để thử chức năng hủy.',CURRENT_TIMESTAMP,CURRENT_TIMESTAMP
FROM public.users c, public.users m, assessment.internship_batch_links b
WHERE c.email='candidate3@rikkeijobs.test' AND m.email='mentor1@rikkeijobs.test' AND b.pm_batch_id='IOC-JB-2026-09'
ON CONFLICT DO NOTHING;

INSERT INTO assessment.evaluation_scores (evaluation_id,criterion_id,score,comment)
SELECT e.id,s.criterion::uuid,s.score,s.comment
FROM (VALUES
 ('b1000000-0000-0000-0000-000000000001',72,'Nắm cú pháp, cần xử lý lỗi kỹ hơn'),
 ('b1000000-0000-0000-0000-000000000003',65,'Truy vấn đúng, thiếu chỉ mục')
) s(criterion,score,comment)
JOIN assessment.evaluations e ON e.id='86600000-0000-0000-0000-000000000001' AND e.status='DRAFT'
ON CONFLICT DO NOTHING;
COMMIT;

-- Phân công bên mock lms-pm nằm trong bộ nhớ, mất khi mock khởi động lại. Đăng ký lại (409 = đã có):
--   POST http://localhost:9000/pm/batches/IOC-JB-2026-12/members {"lmsUserId":"lms-sv-002"}
--   POST http://localhost:9000/pm/batches/IOC-JB-2026-09/members {"lmsUserId":"lms-sv-003"}
--   Header: X-Service-Key: <LMS_SERVICE_KEY>
