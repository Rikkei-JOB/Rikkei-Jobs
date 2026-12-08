package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.entity.*;
import com.rikkei.jobs.recruitment.repository.*;
import com.rikkei.jobs.recruitment.service.InternshipPlacementService;
import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class InternshipPlacementTest {
    final ApplicationRepository applications=mock(ApplicationRepository.class);
    final InternshipPlacementRepository placements=mock(InternshipPlacementRepository.class);
    final InternshipJobClient jobs=mock(InternshipJobClient.class);
    final LmsIdentityClient identity=mock(LmsIdentityClient.class);
    final InternshipPmClient pm=mock(InternshipPmClient.class);
    final UUID user=UUID.randomUUID(), job=UUID.randomUUID(), staff=UUID.randomUUID();
    InternshipPlacementService service() {return new InternshipPlacementService(applications,placements,jobs,identity,pm);}
    Application application(ApplicationStatus status) {
        var a=new Application();a.setId(UUID.randomUUID());a.setUserId(user);a.setJobId(job);a.setStatus(status);
        a.setCompanyId(UUID.randomUUID());
        when(applications.findAllForUserUpdate(user)).thenReturn(List.of(a));
        when(jobs.get(job)).thenReturn(new InternshipJobClient.Context(job,a.getCompanyId(),"A","IOC","INTERNSHIP","APPROVED",null,12));
        when(identity.lmsUserId(user)).thenReturn("lms-sv-002");
        when(placements.saveAndFlush(any())).thenAnswer(i->i.getArgument(0));
        return a;
    }
    @Test void rejectsNonHiredBeforeCallingPm() {
        application(ApplicationStatus.OFFER);
        assertThatThrownBy(()->service().place(staff,job,user,"IOC-12")).isInstanceOf(ConflictException.class);
        verifyNoInteractions(pm);verify(placements,never()).saveAndFlush(any());
    }
    @Test void recordsMatchingHiredApplicationAfterMembership() {
        var a=application(ApplicationStatus.HIRED);
        var result=service().place(staff,job,user,"IOC-12");
        assertThat(result.getApplicationId()).isEqualTo(a.getId());
        assertThat(result.getBatchId()).isEqualTo("IOC-12");
        assertThat(result.getStatus()).isEqualTo("PLACED");
        var order=inOrder(pm,placements);
        order.verify(pm).ensureMember("IOC-12","lms-sv-002");
        order.verify(placements).saveAndFlush(any());
    }
    @Test void pmFailureNeverSavesPlacement() {
        application(ApplicationStatus.HIRED);
        doThrow(new RecruitmentDependencyException(503,"EXTERNAL_UNAVAILABLE","PM unavailable"))
            .when(pm).ensureMember("IOC-12","lms-sv-002");
        assertThatThrownBy(()->service().place(staff,job,user,"IOC-12")).isInstanceOf(RecruitmentDependencyException.class);
        verify(placements,never()).saveAndFlush(any());
    }
    @Test void cancellationIsIdempotentAndNeverCallsPm() {
        var p=new InternshipPlacement();p.setId(UUID.randomUUID());p.setStatus("PLACED");
        when(placements.findForUpdate(p.getId())).thenReturn(Optional.of(p));
        service().cancel(staff,p.getId());var at=p.getCancelledAt();
        service().cancel(UUID.randomUUID(),p.getId());
        assertThat(p.getStatus()).isEqualTo("CANCELLED");
        assertThat(p.getCancelledAt()).isEqualTo(at);assertThat(p.getCancelledBy()).isEqualTo(staff);
        verifyNoInteractions(pm);
    }
}
