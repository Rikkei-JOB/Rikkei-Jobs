package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.client.GoogleMeetApi;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class GoogleMeetApiTest {
    @Test void rejectsRedirectEvenWithAValidSpaceBody() throws Exception {
        try (var google = new GoogleMeetStub()) {
            google.spaceStatus = 302;
            assertTrue(assertThrows(GoogleMeetApi.CreateFailure.class,
                () -> new GoogleMeetApi(google.client()).create("token")).uncertain());
        }
    }
    @Test void rejectsTrailingJsonTokensAndMalformedTrailingContent() throws Exception {
        try (var google = new GoogleMeetStub()) {
            for (String trailing : new String[]{" garbage", " {}"}) {
                google.spaceBody = "{\"name\":\"spaces/test\",\"meetingUri\":\"https://meet.google.com/abc-defg-hij\"}" + trailing;
                assertTrue(assertThrows(GoogleMeetApi.CreateFailure.class,
                    () -> new GoogleMeetApi(google.client()).create("token")).uncertain());
            }
        }
    }
    @Test void timeoutAfterHeadersAndDroppedResponseDoNotRetry() throws Exception {
        try (var google = new GoogleMeetStub()) {
            var release = new CountDownLatch(1);
            google.afterSpaceHeaders = () -> { try { release.await(); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); } };
            try {
                assertTrue(assertThrows(GoogleMeetApi.CreateFailure.class,
                    () -> new GoogleMeetApi(google.client(100)).create("token")).uncertain());
            } finally { release.countDown(); }
            assertEquals(1, google.spaces.get());
            google.afterSpaceHeaders = () -> {}; google.dropSpaceResponse = true;
            assertTrue(assertThrows(GoogleMeetApi.CreateFailure.class,
                () -> new GoogleMeetApi(google.client()).create("token")).uncertain());
            assertEquals(2, google.spaces.get());
        }
    }
    @Test void acceptsGoogleMeetUriAndSendsAuthenticatedPost() throws Exception {
        try (var google = new GoogleMeetStub()) {
            var space = new GoogleMeetApi(google.client()).create("test-access");
            assertEquals("spaces/test-space", space.name()); assertEquals("https://meet.google.com/abc-defg-hij", space.meetingUri());
            assertEquals("Bearer test-access", google.authorization); assertEquals("{}", google.spaceRequest); assertEquals(1, google.spaces.get());
        }
    }
    @Test void malformedSuccessIsUncertain() throws Exception {
        try (var google = new GoogleMeetStub()) {
            var api = new GoogleMeetApi(google.client());
            for (String url : new String[]{"http://meet.google.com/abc", "https://meet.google.com.example.org/abc", "https://user@meet.google.com/abc", "https://meet.google.com:444/abc"}) {
                google.spaceBody = "{\"name\":\"spaces/test\",\"meetingUri\":\"" + url + "\"}";
                assertTrue(assertThrows(GoogleMeetApi.CreateFailure.class, () -> api.create("token")).uncertain());
            }
            for (String body : new String[]{"{}", "invalid", "{\"name\":\"other/test\",\"meetingUri\":\"https://meet.google.com/abc-defg-hij\"}"}) {
                google.spaceBody = body;
                assertTrue(assertThrows(GoogleMeetApi.CreateFailure.class, () -> api.create("token")).uncertain());
            }
        }
    }
    @Test void rejectionCanRetryButServerFailureCannot() throws Exception {
        try (var google = new GoogleMeetStub()) {
            var api = new GoogleMeetApi(google.client());
            for (int status : new int[]{400, 401, 403, 404, 429, 500, 503, 302}) {
                google.spaceStatus = status; google.spaceBody = "{\"error\":\"secret-upstream-body\"}";
                var failure = assertThrows(GoogleMeetApi.CreateFailure.class, () -> api.create("secret-access"));
                assertEquals(status >= 500 || status == 302, failure.uncertain()); assertNull(failure.getCause());
                assertFalse(failure.toString().contains("secret"));
            }
            assertEquals(8, google.spaces.get()); // No automatic POST retries.
        }
    }
    @Test void responseTimeoutIsUncertainAndDoesNotRetry() throws Exception {
        try (var google = new GoogleMeetStub()) {
            var release = new CountDownLatch(1);
            google.beforeSpace = () -> { try { release.await(); } catch (InterruptedException ex) { Thread.currentThread().interrupt(); } };
            try {
                var api = new GoogleMeetApi(google.client(100));
                assertTrue(assertThrows(GoogleMeetApi.CreateFailure.class, () -> api.create("token")).uncertain());
                assertEquals(1, google.spaces.get());
            } finally { release.countDown(); }
        }
    }
}
