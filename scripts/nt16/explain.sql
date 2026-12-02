-- NT-16: EXPLAIN các truy vấn của màn tìm ứng viên, TRƯỚC và SAU chỉ mục NT-16, trên cùng một bộ dữ liệu.
-- Chạy sau khi đã seed và đã gọi API tìm ít nhất một lần cho JD seed #1 (để match_scores có dữ liệu):
--   docker exec -i rikkei-postgres psql -U postgres -d rikkei_jobs -v ON_ERROR_STOP=1 < scripts/nt16/explain.sql
-- Phần "TRƯỚC" bỏ tạm các chỉ mục trong một transaction rồi ROLLBACK, nên không làm mất chỉ mục thật.
-- company.job_skills không có chỉ mục mới: khoá chính (job_id, skill_id) đã có job_id đứng đầu, xem truy vấn (3).

\pset pager off
SELECT md5('nt16-job-1')::uuid AS job \gset
SELECT skill_id AS skill FROM company.job_skills WHERE job_id = :'job' ORDER BY skill_id LIMIT 1 \gset

\echo '================ TRƯỚC: bỏ tạm chỉ mục NT-16 ================'
BEGIN;
DROP INDEX company.ix_match_scores_job_score;
DROP INDEX company.ix_candidate_index_skills_skill;
DROP INDEX profile.ix_skill_scores_skill_verified;
\echo '--- (1) Trang kết quả: 20 ứng viên điểm cao nhất của JD (company-service, CandidateIndexRepository.page)'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT m.user_id, m.score, m.detail, c.full_name, c.avatar_url, c.headline, c.program, c.class_name
FROM company.match_scores m
JOIN company.candidate_index c ON c.user_id = m.user_id
WHERE m.job_id = :'job' AND m.stale = false
ORDER BY m.score DESC, c.sort_name, m.user_id
LIMIT 20 OFFSET 0;

\echo '--- (2) Trang kết quả có điểm tối thiểu 70 và lọc "có kỹ năng X"'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT m.user_id, m.score
FROM company.match_scores m
JOIN company.candidate_index c ON c.user_id = m.user_id
WHERE m.job_id = :'job' AND m.stale = false AND m.score >= 70
  AND EXISTS (SELECT 1 FROM company.candidate_index_skills s WHERE s.user_id = m.user_id AND s.skill_id IN (:'skill'))
ORDER BY m.score DESC, c.sort_name, m.user_id
LIMIT 20 OFFSET 0;

\echo '--- (3) Kỹ năng yêu cầu của JD (job_skills theo job_id)'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT skill_id, required, min_score FROM company.job_skills WHERE job_id = :'job';

\echo '--- (4) profile-service: ứng viên có điểm xác thực ở kỹ năng X (DN-03 lọc theo kỹ năng)'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT p.user_id
FROM profile.candidate_profiles p
JOIN profile.public_candidate_ids v ON v.user_id = p.user_id
WHERE EXISTS (SELECT 1 FROM profile.skill_scores s
              WHERE s.user_id = p.user_id AND s.verified_score IS NOT NULL AND s.skill_id IN (:'skill'))
ORDER BY p.full_name, p.user_id
LIMIT 501;

ROLLBACK;

\echo '================ SAU: có chỉ mục NT-16 ================'
\echo '--- (1) Trang kết quả: 20 ứng viên điểm cao nhất của JD (company-service, CandidateIndexRepository.page)'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT m.user_id, m.score, m.detail, c.full_name, c.avatar_url, c.headline, c.program, c.class_name
FROM company.match_scores m
JOIN company.candidate_index c ON c.user_id = m.user_id
WHERE m.job_id = :'job' AND m.stale = false
ORDER BY m.score DESC, c.sort_name, m.user_id
LIMIT 20 OFFSET 0;

\echo '--- (2) Trang kết quả có điểm tối thiểu 70 và lọc "có kỹ năng X"'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT m.user_id, m.score
FROM company.match_scores m
JOIN company.candidate_index c ON c.user_id = m.user_id
WHERE m.job_id = :'job' AND m.stale = false AND m.score >= 70
  AND EXISTS (SELECT 1 FROM company.candidate_index_skills s WHERE s.user_id = m.user_id AND s.skill_id IN (:'skill'))
ORDER BY m.score DESC, c.sort_name, m.user_id
LIMIT 20 OFFSET 0;

\echo '--- (3) Kỹ năng yêu cầu của JD (job_skills theo job_id)'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT skill_id, required, min_score FROM company.job_skills WHERE job_id = :'job';

\echo '--- (4) profile-service: ứng viên có điểm xác thực ở kỹ năng X (DN-03 lọc theo kỹ năng)'
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT p.user_id
FROM profile.candidate_profiles p
JOIN profile.public_candidate_ids v ON v.user_id = p.user_id
WHERE EXISTS (SELECT 1 FROM profile.skill_scores s
              WHERE s.user_id = p.user_id AND s.verified_score IS NOT NULL AND s.skill_id IN (:'skill'))
ORDER BY p.full_name, p.user_id
LIMIT 501;

\echo '--- (3b) Như (3) nhưng tắt Seq Scan: khoá chính pk_job_skills (job_id, skill_id) phục vụ được lọc theo job_id'
SET enable_seqscan = off;
EXPLAIN (ANALYZE, BUFFERS, COSTS OFF)
SELECT skill_id, required, min_score FROM company.job_skills WHERE job_id = :'job';
RESET enable_seqscan;
