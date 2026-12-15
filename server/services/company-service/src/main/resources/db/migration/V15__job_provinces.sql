-- UI-02 (M3): một JD có thể gắn nhiều tỉnh/thành qua bảng nối job_provinces.
-- Danh mục tỉnh/thành nằm ở provinces.json (không ở DB) nên province_code không có khoá ngoại hay CHECK.
-- Chỉ dùng cú pháp chạy được trên cả PostgreSQL lẫn H2 MODE=PostgreSQL.

CREATE TABLE job_provinces (
    job_id        UUID        NOT NULL,
    province_code VARCHAR(50) NOT NULL,
    CONSTRAINT pk_job_provinces PRIMARY KEY (job_id, province_code),
    CONSTRAINT fk_job_provinces_job FOREIGN KEY (job_id) REFERENCES jobs (id) ON DELETE CASCADE
);

-- Lọc/đếm JD theo tỉnh (bảng công khai lọc theo tỉnh).
CREATE INDEX idx_job_provinces_code ON job_provinces (province_code, job_id);

-- Nới city để chứa tên nhiều tỉnh ghép lại. Cú pháp ALTER COLUMN ... TYPE đã chạy trên cả PostgreSQL lẫn H2.
ALTER TABLE jobs ALTER COLUMN city TYPE VARCHAR(600);

-- Backfill 1: JD có chi nhánh thì lấy tỉnh của chi nhánh (bỏ qua chi nhánh chưa xác định tỉnh, province_code NULL).
INSERT INTO job_provinces (job_id, province_code)
SELECT j.id, b.province_code
FROM jobs j
JOIN company_branch b ON b.id = j.branch_id
WHERE b.province_code IS NOT NULL;

-- Backfill 2: JD chưa có dòng nào trong job_provinces (không chi nhánh, hoặc chi nhánh chưa rõ tỉnh) thì suy tỉnh
-- từ chữ city khi (bỏ khoảng trắng đầu/cuối, không phân biệt hoa thường) khớp tên trong danh mục 34 tỉnh hoặc một
-- bí danh thường gặp. Không khớp thì không chèn (JOIN không ra dòng); không đoán tên tỉnh cũ trước sáp nhập; city giữ nguyên.
INSERT INTO job_provinces (job_id, province_code)
SELECT j.id, m.code
FROM jobs j
JOIN (VALUES
    ('hà nội', 'HA_NOI'),
    ('hồ chí minh', 'HO_CHI_MINH'),
    ('hải phòng', 'HAI_PHONG'),
    ('đà nẵng', 'DA_NANG'),
    ('cần thơ', 'CAN_THO'),
    ('huế', 'HUE'),
    ('an giang', 'AN_GIANG'),
    ('bắc ninh', 'BAC_NINH'),
    ('cà mau', 'CA_MAU'),
    ('cao bằng', 'CAO_BANG'),
    ('đắk lắk', 'DAK_LAK'),
    ('điện biên', 'DIEN_BIEN'),
    ('đồng nai', 'DONG_NAI'),
    ('đồng tháp', 'DONG_THAP'),
    ('gia lai', 'GIA_LAI'),
    ('hà tĩnh', 'HA_TINH'),
    ('hưng yên', 'HUNG_YEN'),
    ('khánh hòa', 'KHANH_HOA'),
    ('lai châu', 'LAI_CHAU'),
    ('lạng sơn', 'LANG_SON'),
    ('lào cai', 'LAO_CAI'),
    ('lâm đồng', 'LAM_DONG'),
    ('nghệ an', 'NGHE_AN'),
    ('ninh bình', 'NINH_BINH'),
    ('phú thọ', 'PHU_THO'),
    ('quảng ngãi', 'QUANG_NGAI'),
    ('quảng ninh', 'QUANG_NINH'),
    ('quảng trị', 'QUANG_TRI'),
    ('sơn la', 'SON_LA'),
    ('tây ninh', 'TAY_NINH'),
    ('thái nguyên', 'THAI_NGUYEN'),
    ('thanh hóa', 'THANH_HOA'),
    ('tuyên quang', 'TUYEN_QUANG'),
    ('vĩnh long', 'VINH_LONG'),
    ('hcm', 'HO_CHI_MINH'),
    ('tp.hcm', 'HO_CHI_MINH'),
    ('tp hcm', 'HO_CHI_MINH'),
    ('tp. hồ chí minh', 'HO_CHI_MINH'),
    ('tp hồ chí minh', 'HO_CHI_MINH'),
    ('thành phố hồ chí minh', 'HO_CHI_MINH'),
    ('sài gòn', 'HO_CHI_MINH'),
    ('hn', 'HA_NOI'),
    ('tp hà nội', 'HA_NOI'),
    ('thành phố hà nội', 'HA_NOI'),
    ('tp đà nẵng', 'DA_NANG'),
    ('thành phố đà nẵng', 'DA_NANG')
-- TRANSLATE 'Đ'->'đ' trước LOWER: trên PostgreSQL locale C, LOWER không hạ chữ Đ (Đà Nẵng, Đắk Lắk...) nên sẽ bỏ NULL.
) AS m (name_key, code) ON m.name_key = LOWER(TRANSLATE(TRIM(j.city), 'Đ', 'đ'))
WHERE NOT EXISTS (SELECT 1 FROM job_provinces jp WHERE jp.job_id = j.id);
