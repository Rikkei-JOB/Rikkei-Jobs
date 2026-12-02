package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.client.MatchScoreBatchClient;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.*;

class MatchScoreBatchClientTest {
    @Test void sendsBoundedIdsAndBothCredentialsAndPreservesZeroMissingAndStale() throws Exception {
        UUID user=UUID.randomUUID(),missing=UUID.randomUUID(),job=UUID.randomUUID();
        var path=new AtomicReference<String>();var body=new AtomicReference<String>();
        var response=new AtomicReference<>("{\"items\":[{\"userId\":\""+user+"\",\"score\":0,\"computedAt\":\"2030-01-01T00:00:00Z\",\"stale\":true}]}");
        var server=HttpServer.create(new InetSocketAddress("localhost",0),0);
        server.createContext("/",exchange->{
            assertThat(exchange.getRequestHeaders().getFirst("Authorization")).isEqualTo("Bearer hr");
            assertThat(exchange.getRequestHeaders().getFirst("X-Internal-Key")).isEqualTo("secret");
            path.set(exchange.getRequestURI().getPath());body.set(new String(exchange.getRequestBody().readAllBytes(),StandardCharsets.UTF_8));
            byte[] bytes=response.get().getBytes(StandardCharsets.UTF_8);exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,bytes.length);try(var out=exchange.getResponseBody()){out.write(bytes);}
        });server.start();
        try {
            var client=new MatchScoreBatchClient(RestClient.builder(),"http://localhost:"+server.getAddress().getPort(),"secret",1000,1000);
            var result=client.get(job,List.of(user,missing),"Bearer hr",false);
            assertThat(result).containsOnlyKeys(user);assertThat(result.get(user).score()).isZero();assertThat(result.get(user).stale()).isTrue();
            assertThat(path.get()).isEqualTo("/internal/jobs/"+job+"/match-scores");assertThat(body.get()).contains(user.toString(),missing.toString(),"userIds");
            client.get(job,List.of(user),"Bearer hr",true);assertThat(path.get()).endsWith("/match-scores/refresh");
            response.set("{\"items\":[{\"userId\":\""+user+"\",\"score\":101,\"computedAt\":\"2030-01-01T00:00:00Z\",\"stale\":false}]}");
            assertThatThrownBy(()->client.get(job,List.of(user),"Bearer hr",false)).isInstanceOf(RecruitmentDependencyException.class);
            assertThatThrownBy(()->client.get(job,Collections.nCopies(101,user),"Bearer hr",false)).isInstanceOf(IllegalArgumentException.class);
        }finally{server.stop(0);}
    }
}
