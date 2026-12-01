-- NT-12: ADMIN thêm, sửa, tắt mẫu phiếu đánh giá. Thứ tự tiêu chí do ADMIN sắp; tiêu chí seed của DG-01 giữ 0
-- và vẫn xếp theo id như trước.
ALTER TABLE evaluation_criteria ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0;
