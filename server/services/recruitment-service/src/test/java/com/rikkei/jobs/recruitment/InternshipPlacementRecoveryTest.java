package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.service.InternshipPlacementService;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class InternshipPlacementRecoveryTest extends ApplicationIntegrationSupport {
    static final Set<String> members=java.util.concurrent.ConcurrentHashMap.newKeySet();
    static final AtomicBoolean loseResponses=new AtomicBoolean();
    static final HttpServer server=startPm();
    @Autowired InternshipPlacementService service;
    @MockBean InternshipJobClient internshipJobs;
    @MockBean LmsIdentityClient lms;
    @DynamicPropertySource static void pm(DynamicPropertyRegistry properties){
        properties.add("app.recruitment.pm-base-url",()->"http://127.0.0.1:"+server.getAddress().getPort());
    }
    static HttpServer startPm(){
        try {
            var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
            server.createContext("/pm/batches/IOC-12/members",e->{
                var json=new com.fasterxml.jackson.databind.ObjectMapper().readTree(e.getRequestBody());
                boolean added=members.add(json.path("lmsUserId").asText());
                if(loseResponses.get()){e.close();return;}
                String body=added?"{\"batchId\":\"IOC-12\",\"lmsUserId\":\"lms-sv-002\"}":"{\"code\":\"ALREADY_MEMBER\"}";
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);e.getResponseHeaders().set("Content-Type","application/json");
                e.sendResponseHeaders(added?201:409,bytes.length);e.getResponseBody().write(bytes);e.close();
            });server.start();return server;
        }catch(Exception e){throw new ExceptionInInitializerError(e);}
    }
    @AfterAll static void stopPm(){server.stop(0);}
    @BeforeEach void ready()throws Exception{
        members.clear();loseResponses.set(false);
        UUID id=apply();jdbc.update("update recruitment.applications set status='HIRED' where id=?",id);
        when(internshipJobs.get(job)).thenReturn(new InternshipJobClient.Context(job,company,"A","IOC","INTERNSHIP","APPROVED",null,12));
        when(lms.lmsUserId(user)).thenReturn("lms-sv-002");
    }
    @AfterEach void clean(){jdbc.update("delete from recruitment.internship_placements");}
    long active(){return jdbc.queryForObject("select count(*) from recruitment.internship_placements where status='PLACED'",Long.class);}
    @Test void lostResponseAfterPmAcceptanceRecoversThroughAlreadyMember(){
        loseResponses.set(true);
        assertThatThrownBy(()->service.place(UUID.randomUUID(),job,user,"IOC-12")).isInstanceOf(RecruitmentDependencyException.class);
        assertThat(members).containsExactly("lms-sv-002");assertThat(active()).isZero();
        loseResponses.set(false);
        service.place(UUID.randomUUID(),job,user,"IOC-12");
        assertThat(active()).isEqualTo(1);
    }
    @Test void actualDatabaseConstraintRollbackAfterPmAcceptanceRecoversThroughAlreadyMember(){
        // Reject the actual INSERT in PostgreSQL, after Hibernate validation and the PM call.
        jdbc.execute("CREATE FUNCTION recruitment.tt02_reject_placement() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN RAISE EXCEPTION 'TT02 deliberate post-PM database failure' USING ERRCODE='23514'; END $$");
        jdbc.execute("CREATE TRIGGER tt02_reject_placement BEFORE INSERT ON recruitment.internship_placements FOR EACH ROW EXECUTE FUNCTION recruitment.tt02_reject_placement()");
        try {
            assertThatThrownBy(()->service.place(UUID.randomUUID(),job,user,"IOC-12"))
                .isInstanceOf(org.springframework.dao.DataIntegrityViolationException.class)
                .hasStackTraceContaining("TT02 deliberate post-PM database failure");
        } finally {
            jdbc.execute("DROP TRIGGER tt02_reject_placement ON recruitment.internship_placements");
            jdbc.execute("DROP FUNCTION recruitment.tt02_reject_placement()");
        }
        assertThat(members).containsExactly("lms-sv-002");assertThat(active()).isZero();
        service.place(UUID.randomUUID(),job,user,"IOC-12");assertThat(active()).isEqualTo(1);
    }
}
