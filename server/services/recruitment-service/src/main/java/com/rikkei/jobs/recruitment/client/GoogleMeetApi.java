package com.rikkei.jobs.recruitment.client;

import java.net.URI;
import java.util.Set;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

public final class GoogleMeetApi {
    private final RestClient client;
    public record Space(String name, String meetingUri) {}
    public static final class CreateFailure extends RuntimeException {
        private final boolean uncertain;
        private final boolean unauthorized;
        public CreateFailure(boolean uncertain, boolean unauthorized) {
            super("Google Meet room creation failed");
            this.uncertain = uncertain; this.unauthorized = unauthorized;
        }
        public boolean uncertain() { return uncertain; }
        public boolean unauthorized() { return unauthorized; }
    }

    public GoogleMeetApi(RestClient client) { this.client = client; }

    public Space create(String accessToken) {
        try {
            var space = client.post().uri("/v2/spaces").headers(h -> h.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON).body("{}").retrieve().body(Space.class);
            if (space == null || space.name() == null || !space.name().matches("spaces/[A-Za-z0-9_-]+")
                || !validMeetingUri(space.meetingUri())) throw new IllegalStateException();
            return space;
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            throw new CreateFailure(!Set.of(400, 401, 403, 404, 429).contains(status), status == 401);
        } catch (RuntimeException ex) {
            throw new CreateFailure(true, false);
        }
    }

    public static boolean validMeetingUri(String value) {
        if (value == null) return false;
        try {
            var uri = URI.create(value);
            return "https".equals(uri.getScheme()) && "meet.google.com".equals(uri.getHost())
                && uri.getUserInfo() == null && uri.getPort() == -1
                && uri.getQuery() == null && uri.getFragment() == null
                && uri.getPath().matches("/[a-z]{3}-[a-z]{4}-[a-z]{3}");
        } catch (IllegalArgumentException ex) { return false; }
    }
}

