-- NT-16: tìm ứng viên theo JD (DN-03) dưới 1 giây với 1.000 hồ sơ công khai.
-- Chỉ dùng cú pháp chạy được trên cả PostgreSQL lẫn H2.

-- Bản sao ứng viên đang công khai, đồng bộ từ profile-service theo "thay đổi từ thời điểm X"
-- (GET /internal/profiles/public-candidates/changes). Chỉ giữ các trường của thẻ ứng viên, không bao giờ có
-- email, số điện thoại, ngày sinh hay địa chỉ (UT-03).
CREATE TABLE candidate_index (
    user_id     UUID                     NOT NULL,
    full_name   VARCHAR(255),
    avatar_url  VARCHAR(1000),
    headline    VARCHAR(255),
    program     VARCHAR(255),
    class_name  VARCHAR(100),
    -- Tên viết thường để sắp xếp như DN-03 (không phân biệt hoa thường) mà không phải gọi hàm trên từng dòng.
    sort_name   VARCHAR(255)             NOT NULL,
    -- Tên và headline viết thường, bỏ dấu tiếng Việt: ô tìm gõ "nguyen van" vẫn ra "Nguyễn Văn".
    search_text VARCHAR(600)             NOT NULL,
    changed_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_candidate_index PRIMARY KEY (user_id)
);

-- Điểm kỹ năng đã xác thực của ứng viên trong bản sao, đủ để tính điểm khớp ngay trong company-service.
CREATE TABLE candidate_index_skills (
    user_id        UUID           NOT NULL,
    skill_id       UUID           NOT NULL,
    verified_score NUMERIC(20, 6) NOT NULL,
    CONSTRAINT pk_candidate_index_skills PRIMARY KEY (user_id, skill_id),
    CONSTRAINT fk_candidate_index_skills_user FOREIGN KEY (user_id) REFERENCES candidate_index (user_id) ON DELETE CASCADE
);
-- Lọc "có ít nhất một kỹ năng trong danh sách" của DN-03.
CREATE INDEX ix_candidate_index_skills_skill ON candidate_index_skills (skill_id, user_id);

-- Mốc đồng bộ: thời điểm thay đổi và user_id của dòng cuối đã nhận từ profile-service.
CREATE TABLE candidate_sync_state (
    id           VARCHAR(20)              NOT NULL,
    synced_until TIMESTAMP WITH TIME ZONE NOT NULL,
    last_user_id UUID                     NOT NULL,
    checked_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_candidate_sync_state PRIMARY KEY (id)
);

-- Trang kết quả: lọc theo JD rồi đọc theo điểm giảm dần, không phải sắp xếp cả tập.
CREATE INDEX ix_match_scores_job_score ON match_scores (job_id, score DESC, user_id);
-- Đánh dấu stale mọi dòng của một ứng viên khi điểm kỹ năng của người đó đổi.
CREATE INDEX ix_match_scores_user ON match_scores (user_id);
