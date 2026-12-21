package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.service.*;
import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.dto.integration.JobApplicationContext;
import com.rikkei.jobs.recruitment.dto.request.OnboardingFilter;
import com.rikkei.jobs.recruitment.entity.ApplicationStatus;
import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class JobBoardServiceTest {
    final UUID job=UUID.randomUUID(), company=UUID.randomUUID();
    final Instant now=Instant.parse("2030-01-01T00:00:00Z");
    final JobApplicationClient jobs=mock(JobApplicationClient.class);
    final IdentityCandidateClient identities=mock(IdentityCandidateClient.class);
    final MatchScoreBatchClient matches=mock(MatchScoreBatchClient.class);
    final JobBoardRepository repo=mock(JobBoardRepository.class);
    final JobBoardService service=new JobBoardService(repo,jobs,identities,matches,Clock.fixed(now,ZoneOffset.UTC),"test-secret");
    final AuthPrincipal hr=new AuthPrincipal(UUID.randomUUID(),Role.HR,company);
    JobBoardServiceTest(){when(jobs.getContext(job)).thenReturn(new JobApplicationContext(job,company,"Java","Rikkei","APPROVED",now,false,List.of()));}
    JobBoardRepository.Row row(UUID user, int index, ApplicationStatus status){return new JobBoardRepository.Row(new UUID(0,index),user,status,now.minusSeconds(index),null,null);}
    @Test void filtersAllMetadataBeforeCountsAndKeysetSlicingAndKeepsZeroScore(){
        var rows=new ArrayList<JobBoardRepository.Row>(); var users=new HashMap<UUID,CandidateIdentity>();var scores=new HashMap<UUID,MatchScoreBatchClient.Score>();
        for(int i=1;i<=65;i++){var u=UUID.randomUUID();rows.add(row(u,i,ApplicationStatus.SUBMITTED)); users.put(u,new CandidateIdentity(u,i<=35?"Đặng Nguyễn":"Other","a@b")); scores.put(u,new MatchScoreBatchClient.Score(u,BigDecimal.ZERO,now,false));}
        when(repo.rows(job,now)).thenReturn(rows);when(identities.getBatch(anyList())).thenReturn(users);when(matches.get(eq(job),anyList(),anyString(),eq(false))).thenReturn(scores);
        var first=service.board(hr,job,"Bearer", "dang nguyen",BigDecimal.ZERO,BigDecimal.ZERO,"AVAILABLE",30,null,null,null);
        assertThat(first.columns()).hasSize(6);var col=first.columns().getFirst();assertThat(col.count()).isEqualTo(35);assertThat(col.items()).hasSize(30);assertThat(col.hasMore()).isTrue();assertThat(col.items().getFirst().matchScore()).isEqualByComparingTo("0");
        var second=service.board(hr,job,"Bearer","dang nguyen",BigDecimal.ZERO,BigDecimal.ZERO,"AVAILABLE",30,ApplicationStatus.SUBMITTED,col.nextCursor(),null);
        assertThat(second.columns().getFirst().items()).hasSize(5);assertThat(second.columns().getFirst().hasMore()).isFalse();
        assertThatThrownBy(()->service.board(hr,job,"Bearer","other",BigDecimal.ZERO,BigDecimal.ZERO,"AVAILABLE",30,ApplicationStatus.SUBMITTED,col.nextCursor(),null)).isInstanceOf(BadRequestException.class);
    }
    @Test void deduplicatesIdentityAndMatchingIntoAtMost100Ids(){
        var rows=new ArrayList<JobBoardRepository.Row>();for(int i=1;i<=1000;i++)rows.add(row(new UUID(1,i/2),i,ApplicationStatus.REJECTED));
        when(repo.rows(job,now)).thenReturn(rows);when(identities.getBatch(anyList())).thenAnswer(a->{var result=new HashMap<UUID,CandidateIdentity>();for(UUID id:a.<List<UUID>>getArgument(0))result.put(id,new CandidateIdentity(id,"Name","a@b"));return result;});when(matches.get(eq(job),anyList(),anyString(),eq(false))).thenReturn(Map.of());
        service.board(hr,job,"Bearer",null,null,null,"ALL",30,null,null,null);
        verify(identities,times(6)).getBatch(argThat(ids->ids.size()<=100 && new HashSet<>(ids).size()==ids.size()));verify(matches,times(6)).get(eq(job),anyList(),anyString(),eq(false));
    }
    @Test void matchOutageIsExplicitAndCannotMasqueradeAsMissingFilter(){
        UUID u=UUID.randomUUID();when(repo.rows(job,now)).thenReturn(List.of(row(u,1,ApplicationStatus.SUBMITTED)));when(identities.getBatch(anyList())).thenReturn(Map.of(u,new CandidateIdentity(u,"Name","a@b")));when(matches.get(eq(job),anyList(),anyString(),eq(false))).thenThrow(new RecruitmentDependencyException(503,"MATCH_UNAVAILABLE","Unavailable"));
        assertThat(service.board(hr,job,"Bearer",null,null,null,"ALL",30,null,null,null).matchDataAvailable()).isFalse();
        assertThatThrownBy(()->service.board(hr,job,"Bearer",null,null,null,"MISSING",30,null,null,null)).isInstanceOf(RecruitmentDependencyException.class);
    }
    @Test void keysetContinuesWhenPreviousPageAnchorMovesOrDisappears(){
        var users=new HashMap<UUID,CandidateIdentity>();var rows=new ArrayList<JobBoardRepository.Row>();
        for(int i=1;i<=35;i++){var u=UUID.randomUUID();rows.add(row(u,i,ApplicationStatus.SUBMITTED));users.put(u,new CandidateIdentity(u,"Name","a@b"));}
        when(repo.rows(job,now)).thenReturn(rows);when(identities.getBatch(anyList())).thenReturn(users);when(matches.get(eq(job),anyList(),anyString(),eq(false))).thenReturn(Map.of());
        var cursor=service.board(hr,job,"Bearer",null,null,null,"ALL",30,null,null,null).columns().getFirst().nextCursor();
        rows.remove(29);
        var second=service.board(hr,job,"Bearer",null,null,null,"ALL",30,ApplicationStatus.SUBMITTED,cursor,null);
        assertThat(second.columns().getFirst().items()).hasSize(5);
        assertThat(second.columns().getFirst().items().getFirst().applicationId()).isEqualTo(new UUID(0,31));
    }
    @Test void refreshUsesDistinctActualApplicantsAndContinuesAfterPartialFailure(){
        var ids=new ArrayList<UUID>();for(int i=1;i<=201;i++)ids.add(new UUID(0,i));when(repo.applicants(job)).thenReturn(ids);
        when(matches.get(eq(job),anyList(),anyString(),eq(true))).thenAnswer(a->{var result=new HashMap<UUID,MatchScoreBatchClient.Score>();for(UUID id:a.<List<UUID>>getArgument(1))result.put(id,new MatchScoreBatchClient.Score(id,BigDecimal.TEN,now,false));return result;});
        var first=service.refresh(hr,job,"Bearer",null,100);assertThat(first.processed()).isEqualTo(100);assertThat(first.total()).isEqualTo(201);assertThat(first.done()).isFalse();
        when(matches.get(eq(job),anyList(),anyString(),eq(true))).thenThrow(new RecruitmentDependencyException(503,"MATCH_UNAVAILABLE","Unavailable"));
        var second=service.refresh(hr,job,"Bearer",first.nextCursor(),100);assertThat(second.failedCount()).isEqualTo(100);assertThat(second.processed()).isEqualTo(100);assertThat(second.done()).isFalse();
        verify(matches,times(2)).get(eq(job),argThat(batch->batch.size()==100),anyString(),eq(true));
    }
    @Test void distinguishesMissingStaleAndWithdrawnAndValidatesLimits(){
        UUID zero=UUID.randomUUID(), stale=UUID.randomUUID(), missing=UUID.randomUUID();
        when(repo.rows(job,now)).thenReturn(List.of(row(zero,1,ApplicationStatus.SUBMITTED),row(stale,2,ApplicationStatus.SCREENING),row(missing,3,ApplicationStatus.WITHDRAWN)));
        when(identities.getBatch(anyList())).thenReturn(Map.of(zero,new CandidateIdentity(zero,"Zero","a@b"),stale,new CandidateIdentity(stale,"Stale","a@b"),missing,new CandidateIdentity(missing,"Missing","a@b")));
        when(matches.get(eq(job),anyList(),anyString(),eq(false))).thenReturn(Map.of(zero,new MatchScoreBatchClient.Score(zero,BigDecimal.ZERO,now,false),stale,new MatchScoreBatchClient.Score(stale,BigDecimal.TEN,now,true)));
        var all=service.board(hr,job,"Bearer",null,null,null,"ALL",30,null,null,null);
        assertThat(all.withdrawnCount()).isEqualTo(1);assertThat(all.columns()).hasSize(6);
        assertThat(service.board(hr,job,"Bearer",null,null,null,"STALE",30,null,null,null).columns().get(1).count()).isEqualTo(1);
        var withdrawn=service.board(hr,job,"Bearer",null,null,null,"MISSING",30,ApplicationStatus.WITHDRAWN,null,null);
        assertThat(withdrawn.columns()).hasSize(7);assertThat(withdrawn.columns().getLast().items().getFirst().matchScore()).isNull();
        assertThatThrownBy(()->service.board(hr,job,"Bearer",null,null,null,"ALL",101,null,null,null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(()->service.board(hr,job,"Bearer",null,BigDecimal.TEN,BigDecimal.ZERO,"ALL",30,null,null,null)).isInstanceOf(BadRequestException.class);
    }

    @Test void onboardingFiltersTheHiredColumnAndScopesItsCursor() {
        UUID applicant = UUID.randomUUID();
        var confirmed = new JobBoardRepository.Row(new UUID(0, 3), applicant, ApplicationStatus.HIRED, now, null, now);
        when(repo.rows(job, now)).thenReturn(List.of(row(applicant, 1, ApplicationStatus.HIRED),
            row(applicant, 2, ApplicationStatus.HIRED), confirmed, row(applicant, 4, ApplicationStatus.SUBMITTED)));
        when(identities.getBatch(anyList())).thenReturn(Map.of(applicant, new CandidateIdentity(applicant, "Nguyễn An", null)));
        when(matches.get(eq(job), anyList(), anyString(), eq(false))).thenReturn(Map.of());

        var pending = service.board(hr, job, "Bearer", null, null, null, "ALL", 1, null, null, OnboardingFilter.PENDING);
        var pendingColumn = pending.columns().stream().filter(c -> c.status() == ApplicationStatus.HIRED).findFirst().orElseThrow();
        assertThat(pendingColumn.count()).isEqualTo(2);
        assertThat(pendingColumn.nextCursor()).isNotNull();
        var boarded = service.board(hr, job, "Bearer", null, null, null, "ALL", 1, ApplicationStatus.HIRED, null, OnboardingFilter.CONFIRMED);
        var confirmedColumn = boarded.columns().stream().filter(c -> c.status() == ApplicationStatus.HIRED).findFirst().orElseThrow();
        assertThat(confirmedColumn.items()).singleElement().satisfies(card -> assertThat(card.onboardConfirmedAt()).isEqualTo(now));
        assertThatThrownBy(() -> service.board(hr, job, "Bearer", null, null, null, "ALL", 1, ApplicationStatus.HIRED,
            pendingColumn.nextCursor(), OnboardingFilter.CONFIRMED)).isInstanceOf(BadRequestException.class);
    }
}
