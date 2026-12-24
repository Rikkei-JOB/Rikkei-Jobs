package com.rikkei.jobs.recruitment.config;

public record GoogleMeetProperties(String clientId, String clientSecret, String refreshToken) {
    public GoogleMeetProperties {
        if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()
            || refreshToken == null || refreshToken.isBlank()) {
            throw new IllegalArgumentException(
                "Google Meet requires GOOGLE_MEET_CLIENT_ID, GOOGLE_MEET_CLIENT_SECRET and GOOGLE_MEET_REFRESH_TOKEN");
        }
    }
    @Override public String toString() { return "GoogleMeetProperties[credentials redacted]"; }
}
