package com.rikkei.jobs.recruitment.client;

import java.net.URI;
import java.util.Set;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

public final class GoogleMeetApi {
    private final RestClient client;
    private static final ObjectReader SPACE_READER = new ObjectMapper()
        .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
        .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readerFor(Space.class);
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
            return client.post().uri("/v2/spaces").headers(h -> h.setBearerAuth(accessToken))
                .contentType(MediaType.APPLICATION_JSON).body("{}").exchange((request, response) -> {
                    int status = response.getStatusCode().value();
                    if (!response.getStatusCode().is2xxSuccessful())
                        throw new CreateFailure(!Set.of(400, 401, 403, 404, 429).contains(status), status == 401);
                    Space space = SPACE_READER.readValue(response.getBody());
                    if (space == null || space.name() == null || !space.name().matches("spaces/[A-Za-z0-9_-]+")
                        || !validMeetingUri(space.meetingUri())) throw new IllegalStateException();
                    return space;
                });
        } catch (CreateFailure ex) {
            throw ex;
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
