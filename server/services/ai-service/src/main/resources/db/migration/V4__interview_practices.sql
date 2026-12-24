-- AI-03: luyện phỏng vấn theo JD. Mỗi phiên 5 câu; phiên giữ lại làm lịch sử, không xoá.
-- JD nằm ở company-service nên job_id không có khoá ngoại; job_title chép lại để danh sách lịch sử khỏi gọi sang service khác.
CREATE TABLE interview_practices (
    id            UUID                     NOT NULL,
    user_id       UUID                     NOT NULL,
    job_id        UUID                     NOT NULL,
    job_title     VARCHAR(255)             NOT NULL,
    status        VARCHAR(12)              NOT NULL,
    overall_score NUMERIC(3, 1),
    summary       TEXT,
    created_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_interview_practices PRIMARY KEY (id),
    CONSTRAINT ck_interview_practices_status CHECK (status IN ('IN_PROGRESS', 'DONE')),
    CONSTRAINT ck_interview_practices_score CHECK (overall_score BETWEEN 0 AND 10)
);
CREATE INDEX ix_interview_practices_user ON interview_practices (user_id, created_at);

-- answer, score, feedback, suggestion trống cho tới khi ứng viên trả lời câu đó.
CREATE TABLE practice_questions (
    id          UUID        NOT NULL,
    practice_id UUID        NOT NULL,
    q_order     INTEGER     NOT NULL,
    question    TEXT        NOT NULL,
    type        VARCHAR(10) NOT NULL,
    answer      TEXT,
    score       INTEGER,
    feedback    TEXT,
    suggestion  TEXT,
    CONSTRAINT pk_practice_questions PRIMARY KEY (id),
    CONSTRAINT fk_practice_questions_practice FOREIGN KEY (practice_id) REFERENCES interview_practices (id) ON DELETE CASCADE,
    CONSTRAINT uq_practice_questions_order UNIQUE (practice_id, q_order),
    CONSTRAINT ck_practice_questions_type CHECK (type IN ('TECH', 'BEHAVIOR')),
    CONSTRAINT ck_practice_questions_score CHECK (score BETWEEN 0 AND 10)
);
