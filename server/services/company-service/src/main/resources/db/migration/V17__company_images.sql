-- DN-01: mảng URL ảnh giới thiệu, phần tử [0] là ảnh đầu; dùng JSON_ARRAY() thay '[]' vì H2 lưu '[]'::jsonb thành chuỗi "[]".
ALTER TABLE companies ADD COLUMN images JSONB NOT NULL DEFAULT JSON_ARRAY()::jsonb;
