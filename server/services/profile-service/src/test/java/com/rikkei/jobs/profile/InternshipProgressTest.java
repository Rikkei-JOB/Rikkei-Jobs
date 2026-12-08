package com.rikkei.jobs.profile;

import com.rikkei.jobs.profile.dto.InternshipProgressDtos.*;
import com.rikkei.jobs.profile.entity.*;
import com.rikkei.jobs.profile.repository.*;
import com.rikkei.jobs.profile.service.InternshipProgressService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class InternshipProgressTest {
    @Test void averagesOnlyScoredAcceptedTasksForRequestedPeriod() {
        UUID user = UUID.randomUUID(), periodId = UUID.randomUUID();
        var period = new Internship();
        period.setId(periodId); period.setUserId(user); period.setBatchId("IOC-A");
        period.setFinalScore(new BigDecimal("3"));
        var internships = mock(InternshipRepository.class);
        var tasks = mock(InternshipTaskRepository.class);
        when(internships.findAllByUserIdIn(Set.of(user))).thenReturn(List.of(period));
        when(tasks.findAllByInternshipIdIn(List.of(periodId))).thenReturn(List.of(
            task(periodId, "8", true), task(periodId, "9", true),
            task(periodId, null, true), task(periodId, "1", false)));
        var result = new InternshipProgressService(internships, tasks)
            .lookup(List.of(new InternshipKey(user, "IOC-A"), new InternshipKey(user, "IOC-B")));
        assertThat(result.getFirst().acceptedTaskCount()).isEqualTo(3);
        assertThat(result.getFirst().provisionalScore()).isEqualByComparingTo("8.50");
        assertThat(result.get(1).available()).isFalse();
        assertThat(result.get(1).provisionalScore()).isNull();
    }
    @Test void separatesPopulatedPeriodsAndKeepsUnscoredAcceptedTasks() {
        UUID user=UUID.randomUUID();
        List<Internship> periods=new ArrayList<>();
        for(String batch:List.of("A","B","C")) {
            var period=new Internship();period.setId(UUID.randomUUID());period.setUserId(user);period.setBatchId(batch);periods.add(period);
        }
        var internships=mock(InternshipRepository.class);var tasks=mock(InternshipTaskRepository.class);
        when(internships.findAllByUserIdIn(Set.of(user))).thenReturn(periods);
        when(tasks.findAllByInternshipIdIn(periods.stream().map(Internship::getId).toList())).thenReturn(List.of(
            task(periods.get(0).getId(),"8",true),task(periods.get(0).getId(),"8",true),task(periods.get(0).getId(),"9",true),
            task(periods.get(1).getId(),"2",true),task(periods.get(2).getId(),null,true)));
        var result=new InternshipProgressService(internships,tasks).lookup(List.of(new InternshipKey(user,"A"),new InternshipKey(user,"B"),new InternshipKey(user,"C")));
        assertThat(result.get(0).provisionalScore()).isEqualByComparingTo("8.33");
        assertThat(result.get(0).acceptedTaskCount()).isEqualTo(3);
        assertThat(result.get(1).provisionalScore()).isEqualByComparingTo("2.00");
        assertThat(result.get(2).available()).isTrue();
        assertThat(result.get(2).acceptedTaskCount()).isEqualTo(1);
        assertThat(result.get(2).provisionalScore()).isNull();
    }
    private InternshipTask task(UUID id, String score, boolean accepted) {
        var task = new InternshipTask(); task.setInternshipId(id);
        task.setAcceptedScore(score == null ? null : new BigDecimal(score));
        task.setAcceptedAt(accepted ? Instant.now() : null);
        return task;
    }
}
