package com.rikkei.jobs.recruitment.client;

import com.fasterxml.jackson.databind.*;
import com.rikkei.jobs.recruitment.config.MeetProviderConfiguration;
import com.rikkei.jobs.recruitment.service.GoogleOAuthSettingsService.Credentials;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class GoogleOAuthClient {
    public record TokenResult(String accessToken,String refreshToken,long expiresIn,String scope) {
        public TokenResult(String accessToken,String refreshToken,long expiresIn){this(accessToken,refreshToken,expiresIn,null);}
        @Override public String toString(){return "OAuth token result [redacted]";}
    }
    public record GoogleIdentity(String sub,String email,boolean verified) {}
    public static final class OAuthFailure extends RuntimeException {
        private final boolean invalidGrant;
        public OAuthFailure(boolean invalidGrant){super("Google authorization request failed");this.invalidGrant=invalidGrant;}
        public boolean invalidGrant(){return invalidGrant;}
    }
    private static final ObjectReader JSON = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).readerFor(JsonNode.class);
    private final RestClient tokenClient,userClient;
    @Autowired public GoogleOAuthClient(RestClient.Builder builder){
        this(MeetProviderConfiguration.googleHttpClient(builder,"https://oauth2.googleapis.com",2000,5000),
            MeetProviderConfiguration.googleHttpClient(builder,"https://openidconnect.googleapis.com",2000,5000));
    }
    public GoogleOAuthClient(RestClient tokenClient,RestClient userClient){this.tokenClient=tokenClient;this.userClient=userClient;}
    public TokenResult exchange(String code,String verifier,String redirectUri,Credentials settings) {
        return form(Map.of("grant_type","authorization_code","code",code,"code_verifier",verifier,"redirect_uri",redirectUri,
            "client_id",settings.clientId(),"client_secret",settings.clientSecret()));
    }
    public TokenResult refresh(String refreshToken,Credentials settings) {
        return form(Map.of("grant_type","refresh_token","refresh_token",refreshToken,
            "client_id",settings.clientId(),"client_secret",settings.clientSecret()));
    }
    private TokenResult form(Map<String,String> values) {
        String form=values.entrySet().stream().map(e->encode(e.getKey())+"="+encode(e.getValue())).collect(Collectors.joining("&"));
        try {
            JsonNode node=tokenClient.post().uri("/token").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(out->out.write(form.getBytes(StandardCharsets.UTF_8))).exchange((req,res)->{
                    boolean successful=res.getStatusCode().is2xxSuccessful();
                    JsonNode body=JSON.readValue(res.getBody());
                    if(!successful)throw new OAuthFailure("invalid_grant".equals(body.path("error").asText()));
                    return body;
                });
            String access=node.path("access_token").asText("");
            if(access.isBlank() || !node.path("expires_in").isIntegralNumber() || node.path("expires_in").asLong()<=0)throw new OAuthFailure(false);
            return new TokenResult(access,node.path("refresh_token").asText(null),node.path("expires_in").asLong(),node.path("scope").asText(null));
        } catch(OAuthFailure ex){throw ex;} catch(Exception ex){throw new OAuthFailure(false);}
    }
    public GoogleIdentity userInfo(String accessToken) {
        try {
            JsonNode node=userClient.get().uri("/v1/userinfo").headers(h->h.setBearerAuth(accessToken)).exchange((req,res)->{
                if(!res.getStatusCode().is2xxSuccessful())throw new OAuthFailure(false);
                return JSON.readValue(res.getBody());
            });
            String sub=node.path("sub").asText(""),email=node.path("email").asText("");
            if(sub.isBlank()||sub.length()>255||email.length()>320||!email.contains("@"))throw new OAuthFailure(false);
            return new GoogleIdentity(sub,email,node.path("email_verified").isBoolean()&&node.path("email_verified").asBoolean());
        } catch(Exception ex){throw new OAuthFailure(false);}
    }
    private static String encode(String value){return URLEncoder.encode(value,StandardCharsets.UTF_8);}
}
