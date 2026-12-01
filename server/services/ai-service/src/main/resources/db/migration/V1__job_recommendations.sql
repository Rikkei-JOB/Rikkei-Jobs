-- AI-01: gợi ý việc làm đã tính cho ứng viên, giữ 24 giờ.
-- fingerprint: băm kỹ năng JD + điểm đã xác thực (company-service trả về); khác đi nghĩa là hồ sơ hoặc JD đã đổi.
CREATE TABLE job_recommendations (
    user_id      UUID                     NOT NULL,
    job_id       UUID                     NOT NULL,
    score        INTEGER                  NOT NULL,
    explanation  TEXT                     NOT NULL,
    ai_generated BOOLEAN                  NOT NULL,
    fingerprint  VARCHAR(64)              NOT NULL,
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_job_recommendations PRIMARY KEY (user_id, job_id),
    CONSTRAINT ck_job_recommendations_score CHECK (score BETWEEN 0 AND 100)
);
