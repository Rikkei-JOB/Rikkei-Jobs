-- AI-02: đoạn văn riêng của từng CV (bản AI viết đã được ứng viên chấp nhận), thay cho nội dung đọc từ hồ sơ.
-- target_id: id dự án; với phần Giới thiệu là chính cv_id. Không có dòng nào nghĩa là CV vẫn đọc theo hồ sơ.
CREATE TABLE cv_texts (
    cv_id UUID NOT NULL REFERENCES cvs(id) ON DELETE CASCADE,
    target_id UUID NOT NULL,
    content VARCHAR(5000) NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    PRIMARY KEY (cv_id, target_id)
);
