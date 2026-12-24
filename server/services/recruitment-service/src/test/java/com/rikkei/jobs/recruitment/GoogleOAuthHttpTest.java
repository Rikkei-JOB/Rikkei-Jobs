package com.rikkei.jobs.recruitment;
import com.rikkei.jobs.recruitment.client.GoogleOAuthClient;
import com.rikkei.jobs.recruitment.service.GoogleOAuthSettingsService.Credentials;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class GoogleOAuthHttpTest {
    @Test void sendsEncodedPkceAndReadsVerifiedGoogleIdentity() throws Exception {
        try(var stub=new GoogleMeetStub()){
            stub.tokenBody="{\"access_token\":\"access\",\"refresh_token\":\"refresh\",\"expires_in\":3600}";
            stub.server.createContext("/v1/userinfo",exchange->{
                assertEquals("Bearer access",exchange.getRequestHeaders().getFirst("Authorization"));
                byte[] body="{\"sub\":\"google-sub\",\"email\":\"recruiting@example.test\",\"email_verified\":true}".getBytes();
                exchange.getResponseHeaders().add("Content-Type","application/json");exchange.sendResponseHeaders(200,body.length);
                exchange.getResponseBody().write(body);exchange.close();
            });
            var client=new GoogleOAuthClient(stub.client(),stub.client());
            var result=client.exchange("code+value","verifier","https://app.example/callback",new Credentials("id","secret","https://app.example/callback",1,1));
            assertEquals("refresh",result.refreshToken());assertTrue(stub.tokenForm.contains("code=code%2Bvalue"));
            assertTrue(stub.tokenForm.contains("code_verifier=verifier"));
            assertEquals("recruiting@example.test",client.userInfo(result.accessToken()).email());
            assertTrue(client.userInfo(result.accessToken()).verified());
        }
    }
    @Test void refreshInvalidGrantIsSafeAndRecognizable() throws Exception {
        try(var stub=new GoogleMeetStub()){
            stub.tokenStatus=400;stub.tokenBody="{\"error\":\"invalid_grant\",\"details\":\"synthetic-secret\"}";
            var client=new GoogleOAuthClient(stub.client(),stub.client());
            var ex=assertThrows(GoogleOAuthClient.OAuthFailure.class,()->client.refresh("refresh",new Credentials("id","secret","x",1,1)));
            assertTrue(ex.invalidGrant());assertFalse(ex.toString().contains("synthetic"));assertNull(ex.getCause());
        }
    }
}
