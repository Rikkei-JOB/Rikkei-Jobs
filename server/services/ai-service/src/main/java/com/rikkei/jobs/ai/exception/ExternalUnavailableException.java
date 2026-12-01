package com.rikkei.jobs.ai.exception;

/** Service khác (company-service) không trả lời được → 503 EXTERNAL_UNAVAILABLE. */
public class ExternalUnavailableException extends RuntimeException {

    public ExternalUnavailableException(String message) {
        super(message);
    }
}
