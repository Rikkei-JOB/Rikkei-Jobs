package com.rikkei.jobs.assessment.config;

/** Hệ thống ngoài (profile-service) không phản hồi hoặc trả lỗi. */
public class ExternalUnavailableException extends RuntimeException {

    public ExternalUnavailableException(String message) {
        super(message);
    }
}
