package com.rikkei.jobs.recruitment.client;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.recruitment.service.*;
import com.rikkei.jobs.recruitment.service.CompanyGoogleConnectionService.Snapshot;
import java.time.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
public final class GoogleMeetRoomClient implements MeetRoomClient {
    private static final class CachedToken { UUID owner; long generation; String access; Instant refreshAt=Instant.MIN; }
    private final ConcurrentHashMap<UUID,CachedToken> cache=new ConcurrentHashMap<>();
    private final GoogleOAuthClient oauth; private final GoogleMeetApi api;
    private final MeetRoomProvisioningStore store; private final CompanyGoogleConnectionService connections; private final Clock clock;
    public GoogleMeetRoomClient(GoogleOAuthClient oauth,GoogleMeetApi api,MeetRoomProvisioningStore store,CompanyGoogleConnectionService connections,Clock clock){
        this.oauth=oauth;this.api=api;this.store=store;this.connections=connections;this.clock=clock;
    }
    private String token(Snapshot snapshot){
        var cached=cache.computeIfAbsent(snapshot.companyId(),id->new CachedToken());
        synchronized(cached){
            if(!snapshot.connectionId().equals(cached.owner)||snapshot.settings().generation()!=cached.generation){
                cached.owner=snapshot.connectionId();cached.generation=snapshot.settings().generation();cached.access=null;cached.refreshAt=Instant.MIN;
            }
            if(cached.access!=null&&clock.instant().isBefore(cached.refreshAt))return cached.access;
            try{
                Instant start=clock.instant();var result=oauth.refresh(snapshot.refreshToken(),snapshot.settings());
                cached.access=result.accessToken();cached.refreshAt=start.plusSeconds(result.expiresIn()).minusSeconds(60);return cached.access;
            }catch(GoogleOAuthClient.OAuthFailure ex){
                cached.access=null;if(ex.invalidGrant())store.credentialRejected(snapshot,clock.instant());throw CompanyGoogleConnectionService.unavailable();
            }
        }
    }
    private void invalidate(Snapshot snapshot,String rejected){
        var cached=cache.get(snapshot.companyId());if(cached==null)return;
        synchronized(cached){if(snapshot.connectionId().equals(cached.owner)&&Objects.equals(rejected,cached.access))cached.access=null;}
    }
    @Override public String create(UUID companyId,UUID slotId,String title,Instant startAt,Instant endAt){
        try{
            var snapshot=connections.snapshot(companyId);var ready=store.findReady(slotId,snapshot);
            if(ready.isPresent()){connections.lockCurrent(snapshot);return ready.get();}
            String access=token(snapshot);var claim=store.claim(slotId,snapshot);
            if(claim.state()==MeetRoomProvisioningStore.State.READY){connections.lockCurrent(snapshot);return claim.meetUrl();}
            GoogleMeetApi.Space space;
            try{space=api.create(access);}catch(GoogleMeetApi.CreateFailure failure){
                if(failure.unauthorized())invalidate(snapshot,access);
                store.fail(slotId,claim.attemptId(),failure.uncertain());throw new MeetRoomProvisioningStore.Unavailable(failure.uncertain());
            }
            store.ready(slotId,claim.attemptId(),space);
            // Keep these locks until the outer booking transaction commits.
            connections.lockCurrent(snapshot);return space.meetingUri();
        }catch(RecruitmentDependencyException ex){throw ex;}
        catch(com.rikkei.jobs.common.config.exception.ConflictException ex){throw ex;}
        catch(RuntimeException ex){throw new RecruitmentDependencyException(503,"MEET_UNAVAILABLE","Không hoàn tất được tạo phòng. Vui lòng liên hệ HR để kiểm tra.");}
    }
}
