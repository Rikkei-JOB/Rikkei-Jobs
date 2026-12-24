package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.entity.InternshipPlacement;
import com.rikkei.jobs.recruitment.repository.InternshipPlacementRepository;
import com.rikkei.jobs.recruitment.service.InternshipPlacementQueryService;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class InternshipPlacementHistoryTransactionTest {
    @Test void downstreamEnrichmentRunsOutsideServiceTransaction() {
        var placements=mock(InternshipPlacementRepository.class);
        var jobs=mock(InternshipJobClient.class);var identities=mock(IdentityCandidateClient.class);
        var pm=mock(InternshipPmClient.class);
        UUID user=UUID.randomUUID(),job=UUID.randomUUID();
        var placement=new InternshipPlacement();placement.setUserId(user);placement.setJobId(job);placement.setBatchId("IOC-12");
        when(placements.findAll(org.mockito.ArgumentMatchers.<Specification<InternshipPlacement>>any(),any(Pageable.class)))
            .thenReturn(new PageImpl<>(List.of(placement)));
        when(identities.getBatch(List.of(user))).thenAnswer(call->{
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            return Map.of(user,new CandidateIdentity(user,"Bình","binh@test.local"));
        });
        when(jobs.lookup(List.of(job))).thenReturn(List.of(new InternshipJobClient.Context(job,UUID.randomUUID(),"A","Java","INTERNSHIP","APPROVED",null,12)));
        when(pm.batches()).thenReturn(List.of());
        var target=new InternshipPlacementQueryService(jobs,placements,identities,mock(InternshipProgressClient.class),mock(JdbcTemplate.class),pm);
        var transactions=new AbstractPlatformTransactionManager(){
            protected Object doGetTransaction(){return new Object();}
            protected void doBegin(Object transaction,TransactionDefinition definition){}
            protected void doCommit(DefaultTransactionStatus status){}
            protected void doRollback(DefaultTransactionStatus status){}
        };
        var factory=new ProxyFactory(target);
        factory.addAdvice(new TransactionInterceptor(transactions,new AnnotationTransactionAttributeSource()));
        var proxy=(InternshipPlacementQueryService)factory.getProxy();
        assertThat(proxy.history(null,null,null,1,20).items().getFirst().fullName()).isEqualTo("Bình");
    }
}
