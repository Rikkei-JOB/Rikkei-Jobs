package com.rikkei.jobs.recruitment.client;

import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.recruitment.service.MeetRoomProvisioningStore;
import java.time.Instant;
import java.util.UUID;

public final class GoogleMeetRoomClient implements MeetRoomClient {
    private final GoogleMeetTokenClient tokens;
    private final GoogleMeetApi api;
    private final MeetRoomProvisioningStore store;

    public GoogleMeetRoomClient(GoogleMeetTokenClient tokens, GoogleMeetApi api, MeetRoomProvisioningStore store) {
        this.tokens = tokens; this.api = api; this.store = store;
    }

    @Override public String create(UUID slotId, String title, Instant startAt, Instant endAt) {
        try {
            var ready = store.findReady(slotId);
            if (ready.isPresent()) return ready.get();
            String accessToken = tokens.accessToken(); // No durable claim until authentication succeeds.
            var claim = store.claim(slotId);
            if (claim.state() == MeetRoomProvisioningStore.State.READY) return claim.meetUrl();
            GoogleMeetApi.Space space;
            try {
                space = api.create(accessToken);
            } catch (GoogleMeetApi.CreateFailure failure) {
                if (failure.unauthorized()) tokens.invalidate();
                store.fail(slotId, claim.attemptId(), failure.uncertain());
                throw new MeetRoomProvisioningStore.Unavailable(failure.uncertain());
            }
            // If this write fails, leave CREATING; expiry blocks recreation as UNKNOWN.
            store.ready(slotId, claim.attemptId(), space);
            return space.meetingUri();
        } catch (RecruitmentDependencyException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new RecruitmentDependencyException(503, "MEET_UNAVAILABLE",
                "Không thể hoàn tất tạo phòng phỏng vấn. Vui lòng liên hệ HR để kiểm tra.");
        }
    }
}
