package com.rikkei.jobs.recruitment;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
@SpringBootTest(properties={"app.recruitment.google-oauth.encryption-key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
    "app.recruitment.google-oauth.key-id=test"})
class GoogleOAuthSettingsApiTest extends ApplicationIntegrationSupport {
    static final String URL="/recruitment/admin/integrations/google-oauth";
    @BeforeEach void resetGoogle() {
        jdbc.update("delete from recruitment.google_oauth_audit");
        jdbc.update("update recruitment.google_oauth_settings set enabled=false,client_id=null,secret_cipher=null,revision=0,credential_generation=0 where id=1");
    }
    String admin() { return token(UUID.randomUUID(),Role.ADMIN,null); }
    String updateBody(long revision, String id, String secret) {
        return "{\"expectedRevision\":"+revision+",\"enabled\":true,\"clientId\":\""+id+"\""+(secret==null?"":",\"clientSecret\":\""+secret+"\"")+"}";
    }
    @Test void adminUpdatesWithoutDisclosingSecretAndStaleWriteIsRejected() throws Exception {
        String response=mvc.perform(put(URL).header("Authorization",admin()).contentType("application/json")
            .content(updateBody(0,"client","private-client-secret"))).andExpect(status().isOk())
            .andExpect(jsonPath("$.secretConfigured").value(true)).andExpect(jsonPath("$.revision").value(1))
            .andExpect(jsonPath("$.updatedAt").value("2030-01-01T00:00:00Z"))
            .andReturn().getResponse().getContentAsString();
        assertFalse(response.contains("private-client-secret"));
        String cipher=jdbc.queryForObject("select secret_cipher from recruitment.google_oauth_settings where id=1",String.class);
        assertFalse(cipher.contains("private-client-secret"));
        mvc.perform(put(URL).header("Authorization",admin()).contentType("application/json").content(updateBody(0,"client","stale")))
            .andExpect(status().isConflict());
        mvc.perform(put(URL).header("Authorization",admin()).contentType("application/json").content(updateBody(1,"client",null)))
            .andExpect(status().isOk());
        assertEquals(cipher,jdbc.queryForObject("select secret_cipher from recruitment.google_oauth_settings where id=1",String.class));
        mvc.perform(put(URL).header("Authorization",admin()).contentType("application/json").content(updateBody(2,"different",null)))
            .andExpect(status().isBadRequest());
        mvc.perform(get(URL).header("Authorization",admin())).andExpect(status().isOk()).andExpect(jsonPath("$.clientSecret").doesNotExist());
        assertEquals(2,count("google_oauth_audit"));
    }
    @Test void otherRolesCannotReadOrWriteSettings() throws Exception {
        for (Role role : new Role[]{Role.HR,Role.STAFF,Role.CANDIDATE}) {
            String auth=token(UUID.randomUUID(),role,company);
            mvc.perform(get(URL).header("Authorization",auth)).andExpect(status().isForbidden());
            mvc.perform(put(URL).header("Authorization",auth).contentType("application/json").content(updateBody(0,"id","secret")))
                .andExpect(status().isForbidden());
        }
    }
    @Test void requestDtosDoNotExposeSecretsToSpringDebugLogging() throws Exception {
        var logger=(ch.qos.logback.classic.Logger)org.slf4j.LoggerFactory.getLogger("org.springframework.web.servlet.mvc.method.annotation.RequestResponseBodyMethodProcessor");
        var old=logger.getLevel();var appender=new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        appender.start();logger.addAppender(appender);logger.setLevel(ch.qos.logback.classic.Level.DEBUG);
        try{
            mvc.perform(put(URL).header("Authorization",admin()).contentType("application/json").content(updateBody(0,"id","sensitive-debug-marker"))).andExpect(status().isOk());
            String output=appender.list.stream().map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage).collect(java.util.stream.Collectors.joining("\n"));
            assertFalse(output.contains("sensitive-debug-marker"));
            assertFalse(new com.rikkei.jobs.recruitment.service.CompanyGoogleConnectionService.CompleteRequest("private-code-marker","state").toString().contains("private-code-marker"));
        }finally{logger.setLevel(old);logger.detachAppender(appender);appender.stop();}
    }
    @Test void malformedFullUpdatesCannotDisableOrClearPlatformConfiguration() throws Exception {
        mvc.perform(put(URL).header("Authorization",admin()).contentType("application/json").content(updateBody(0,"client","secret"))).andExpect(status().isOk());
        for(String body: new String[]{
            "{\"expectedRevision\":1,\"clientId\":\"client\",\"clientSecret\":\"new\"}",
            "{\"expectedRevision\":1,\"enabled\":null,\"clientId\":\"client\"}",
            "{\"expectedRevision\":1,\"enabled\":false}",
            "{\"enabled\":true,\"clientId\":\"client\"}"}){
            mvc.perform(put(URL).header("Authorization",admin()).contentType("application/json").content(body)).andExpect(status().isBadRequest());
        }
        mvc.perform(get(URL).header("Authorization",admin())).andExpect(status().isOk())
            .andExpect(jsonPath("$.enabled").value(true)).andExpect(jsonPath("$.revision").value(1)).andExpect(jsonPath("$.clientId").value("client"));
        mvc.perform(put(URL).header("Authorization",admin()).contentType("application/json")
            .content("{\"expectedRevision\":1,\"enabled\":false,\"clientId\":null}")).andExpect(status().isOk());
    }
}
