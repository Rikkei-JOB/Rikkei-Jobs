-- DN-02: mảng URL ảnh của JD, phần tử [0] là ảnh đầu; dùng JSON_ARRAY() thay '[]' vì H2 lưu '[]'::jsonb thành chuỗi "[]".
ALTER TABLE jobs ADD COLUMN images JSONB NOT NULL DEFAULT JSON_ARRAY()::jsonb;
