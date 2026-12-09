package com.rikkei.jobs.recruitment.client;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import java.time.Clock;
import java.time.Instant;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

public final class GoogleMeetTokenClient {
    private final RestClient client;
    private final String tokenPath, clientId, clientSecret, refreshToken;
    private final Clock clock;
    private String cachedToken;
    private Instant refreshAt = Instant.MIN;
    private record Token(@JsonProperty("access_token") String accessToken,
                         @JsonProperty("expires_in") Long expiresIn) {}

    public GoogleMeetTokenClient(RestClient client, String tokenPath, String clientId,
                                 String clientSecret, String refreshToken, Clock clock) {
        this.client = client; this.tokenPath = tokenPath; this.clientId = clientId;
        this.clientSecret = clientSecret; this.refreshToken = refreshToken; this.clock = clock;
    }

    public synchronized String accessToken() {
        if (cachedToken != null && clock.instant().isBefore(refreshAt)) return cachedToken;
        try {
            String form = "grant_type=refresh_token&client_id=" + encode(clientId)
                + "&client_secret=" + encode(clientSecret) + "&refresh_token=" + encode(refreshToken);
            // Measure expiry from before the request so network time never extends token lifetime.
            Instant requestedAt = clock.instant();
            var token = client.post().uri(tokenPath).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                // Object/string body overloads log their content at DEBUG. Stream credentials instead.
                .body(out -> out.write(form.getBytes(StandardCharsets.UTF_8))).retrieve().body(Token.class);
            if (token == null || token.accessToken() == null || token.accessToken().isBlank()
                || token.expiresIn() == null || token.expiresIn() <= 0) throw new IllegalStateException();
            refreshAt = requestedAt.plusSeconds(token.expiresIn()).minusSeconds(60);
            cachedToken = token.accessToken();
            return cachedToken;
        } catch (RuntimeException ex) {
            cachedToken = null; refreshAt = Instant.MIN;
            // Do not retain the cause: HTTP exceptions can contain credential-bearing response bodies.
            throw new RecruitmentDependencyException(503, "MEET_UNAVAILABLE",
                "Không thể kết nối tài khoản Google tuyển dụng. Vui lòng liên hệ quản trị viên.");
        }
    }

    public synchronized void invalidate() { cachedToken = null; refreshAt = Instant.MIN; }
    private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
}
