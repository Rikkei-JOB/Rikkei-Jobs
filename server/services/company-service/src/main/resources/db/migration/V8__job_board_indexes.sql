-- DN-04: index cho trang việc làm (lọc theo thành phố và kỹ năng).
-- idx_jobs_city: theo đề bài. Bộ lọc hiện dùng LIKE '%x%' trên lower(city)
-- nên index này chưa được dùng cho khớp một phần.
-- idx_job_skills_skill_id: phục vụ subquery lọc theo kỹ năng.
CREATE INDEX idx_jobs_city ON jobs (city);
CREATE INDEX idx_job_skills_skill_id ON job_skills (skill_id);
