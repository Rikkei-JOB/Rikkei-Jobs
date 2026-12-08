package com.rikkei.jobs.recruitment;
import com.rikkei.jobs.recruitment.client.HttpInternshipPmClient;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.*;
class InternshipPmClientTest {
    @Test void sendsExactIdsAndOnlyAcceptsExplicitAlreadyMemberConflict() throws Exception {
        var body=new AtomicReference<String>();var path=new AtomicReference<String>();
        var response=new AtomicReference<String>("{\"batchId\":\"IOC-12\",\"lmsUserId\":\"lms-sv-002\"}");
        var status=new java.util.concurrent.atomic.AtomicInteger(201);
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",e->{
            path.set(e.getRequestURI().getPath());body.set(new String(e.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));
            byte[] bytes=response.get().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            e.getResponseHeaders().add("Content-Type","application/json");
            e.sendResponseHeaders(status.get(),bytes.length);e.getResponseBody().write(bytes);e.close();
        });server.start();
        try {
            var client=new HttpInternshipPmClient(RestClient.builder(),"http://127.0.0.1:"+server.getAddress().getPort(),"test-key");
            client.ensureMember("IOC-12","lms-sv-002");
            assertThat(path.get()).isEqualTo("/pm/batches/IOC-12/members");
            assertThat(new com.fasterxml.jackson.databind.ObjectMapper().readTree(body.get()).get("lmsUserId").asText()).isEqualTo("lms-sv-002");
            status.set(202);
            assertThatThrownBy(()->client.ensureMember("IOC-12","lms-sv-002")).isInstanceOf(RecruitmentDependencyException.class);
            status.set(409);response.set("{\"code\":\"ALREADY_MEMBER\"}");
            client.ensureMember("IOC-12","lms-sv-002");
            response.set("{\"code\":\"OTHER_CONFLICT\"}");
            assertThatThrownBy(()->client.ensureMember("IOC-12","lms-sv-002")).isInstanceOf(RecruitmentDependencyException.class);
            status.set(503);
            assertThatThrownBy(()->client.ensureMember("IOC-12","lms-sv-002")).isInstanceOf(RecruitmentDependencyException.class);
            status.set(201);response.set("{\"batchId\":\"OTHER\",\"lmsUserId\":\"lms-sv-002\"}");
            assertThatThrownBy(()->client.ensureMember("IOC-12","lms-sv-002")).isInstanceOf(RecruitmentDependencyException.class);
        } finally {server.stop(0);}
    }
}
