-- NT-16: tìm ứng viên theo JD (DN-03) dưới 1 giây với 1.000 hồ sơ công khai.
-- company-service giữ bản sao ứng viên công khai và chỉ hỏi profile-service những người thay đổi từ lần trước.
-- Chỉ dùng cú pháp chạy được trên cả PostgreSQL lẫn H2.

-- Mốc "điểm kỹ năng của ứng viên vừa tính lại". Không dựa được vào skill_scores.updated_at: kỹ năng bị xoá hẳn
-- (hết bằng chứng) không để lại dòng nào mang thời điểm mới.
ALTER TABLE skill_profile_states ADD COLUMN skills_changed_at TIMESTAMP(6) WITH TIME ZONE;
CREATE INDEX ix_skill_profile_states_skills_changed ON skill_profile_states (skills_changed_at);

-- Đọc thay đổi theo thời gian: công khai, rút, duyệt, sửa hồ sơ đều cập nhật candidate_profiles.updated_at.
CREATE INDEX ix_candidate_profiles_updated_at ON candidate_profiles (updated_at);

-- Lọc "có kỹ năng X với điểm xác thực" (DN-03 lọc theo kỹ năng, NT-16 yêu cầu chỉ mục skill_scores(skill_id, verified_score)).
-- candidate_profiles(visibility) đã có ix_candidate_profiles_visibility_updated_at (visibility đứng đầu) từ V11.
CREATE INDEX ix_skill_scores_skill_verified ON skill_scores (skill_id, verified_score);
