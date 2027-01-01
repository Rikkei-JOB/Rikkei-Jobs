package com.rikkei.jobs.company.service;

import com.rikkei.jobs.company.dto.response.CloudinarySignResponse;
import java.util.UUID;

/** Dịch vụ cấp chữ ký upload ảnh giới thiệu lên Cloudinary cho HR (DN-01/DN-02). */
public interface CloudinarySignatureService {

    /**
     * Ký một lần upload ảnh giới thiệu cho HR thuộc công ty đang hoạt động.
     * Thứ tự kiểm tra lỗi:
     * <ol>
     *   <li>HR chưa gắn công ty → ném {@code ResourceNotFoundException} (404).</li>
     *   <li>Công ty đang ở trạng thái {@code LOCKED} → ném {@code CompanyException(COMPANY_LOCKED)} (403).</li>
     *   <li>Chưa cấu hình đủ thông tin Cloudinary → ném {@code CompanyException(IMAGE_UPLOAD_NOT_CONFIGURED)} (503).</li>
     * </ol>
     */
    CloudinarySignResponse signUpload(UUID hrUserId);
}
