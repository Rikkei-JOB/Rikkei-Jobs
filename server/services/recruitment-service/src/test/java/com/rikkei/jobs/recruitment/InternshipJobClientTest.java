package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.client.HttpInternshipJobClient;
import com.sun.net.httpserver.HttpServer;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;
import static org.assertj.core.api.Assertions.assertThat;

class InternshipJobClientTest {
    @Test void searchEncodesSpecialCharactersAndUsesInternalKey() throws Exception {
        var query=new AtomicReference<String>();var key=new AtomicReference<String>();
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/internal/jobs/internship-demands",exchange->{
            query.set(exchange.getRequestURI().getRawQuery());key.set(exchange.getRequestHeaders().getFirst("X-Internal-Key"));
            byte[] bytes="{\"items\":[],\"total\":0,\"page\":1,\"size\":20}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type","application/json");exchange.sendResponseHeaders(200,bytes.length);
            exchange.getResponseBody().write(bytes);exchange.close();
        });server.start();
        try {
            var client=new HttpInternshipJobClient(RestClient.builder(),"http://127.0.0.1:"+server.getAddress().getPort(),"test-internal-key");
            client.demands(1,20,"Java & Spring + 100%_");
            String encoded=java.util.Arrays.stream(query.get().split("&")).filter(p->p.startsWith("q=")).findFirst().orElseThrow().substring(2);
            assertThat(URLDecoder.decode(encoded,StandardCharsets.UTF_8)).isEqualTo("Java & Spring + 100%_");
            assertThat(key.get()).isEqualTo("test-internal-key");
        } finally {server.stop(0);}
    }
}
