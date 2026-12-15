-- UI-02 (M2): chi nhánh có mã tỉnh/thành. Cột để NULL: NULL là chi nhánh cũ chưa xác định được tỉnh.
-- Danh mục tỉnh/thành nằm ở provinces.json (không ở DB) nên không có khoá ngoại hay CHECK.
-- Chỉ dùng cú pháp chạy được trên cả PostgreSQL lẫn H2 MODE=PostgreSQL.

ALTER TABLE company_branch ADD COLUMN province_code VARCHAR(50);

-- Backfill: gán mã tỉnh khi city (bỏ khoảng trắng đầu/cuối, không phân biệt hoa thường) khớp tên trong
-- danh mục 34 tỉnh hoặc một bí danh thường gặp. Không khớp thì subquery trả NULL nên province_code vẫn NULL (cột vừa thêm), không đổi city.
-- Không đoán tên tỉnh cũ trước sáp nhập (ví dụ "Bình Dương"): để NULL cho HR tự chọn lại.
UPDATE company_branch
SET province_code = (
    SELECT m.code
    FROM (VALUES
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
    ) AS m (name_key, code)
    -- TRANSLATE 'Đ'->'đ' trước LOWER: trên PostgreSQL locale C, LOWER không hạ chữ Đ nên các tỉnh Đà Nẵng,
    -- Đắk Lắk, Điện Biên, Đồng Nai, Đồng Tháp, Lâm Đồng sẽ không khớp và bị bỏ NULL.
    WHERE m.name_key = LOWER(TRANSLATE(TRIM(company_branch.city), 'Đ', 'đ'))
);
