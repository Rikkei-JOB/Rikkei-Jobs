package com.rikkei.jobs.assessment.client;

import java.util.UUID;

/** Hỏi profile-service xem hồ sơ ứng viên có đang công khai (PUBLIC) hay không. */
public interface PublicProfileClient {

    /**
     * @param bearerToken header Authorization của người gọi, chuyển tiếp nguyên văn
     * @throws com.rikkei.jobs.assessment.config.ExternalUnavailableException khi profile-service lỗi hoặc không phản hồi
     */
    boolean isPublic(UUID userId, String bearerToken);
}
