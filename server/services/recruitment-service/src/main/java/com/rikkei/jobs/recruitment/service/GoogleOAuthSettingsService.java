package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.common.config.exception.*;
import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.recruitment.config.GoogleOAuthCrypto;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.time.Clock;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GoogleOAuthSettingsService {
    public record UpdateSettings(@NotNull @Min(0) Long expectedRevision, @NotNull Boolean enabled,
                                 @JsonProperty(value="clientId",required=true) @Size(max=255) String clientId,
                                 @Size(max=8192) String clientSecret) {
        @Override public String toString(){return "Google OAuth settings update [redacted]";}
    }
    public record SettingsView(boolean enabled,String clientId,boolean secretConfigured,boolean ready,String redirectUri,
                               long revision,long credentialGeneration,String updatedAt) {}
    public record Credentials(String clientId,String clientSecret,String redirectUri,long revision,long generation) {
        @Override public String toString(){ return "Google OAuth credentials [redacted]"; }
    }
    private final JdbcTemplate jdbc;
    private final GoogleOAuthCrypto crypto;
    private final Clock clock;
    private final String redirectUri;
    public GoogleOAuthSettingsService(JdbcTemplate jdbc,GoogleOAuthCrypto crypto,Clock clock,
        @Value("${app.recruitment.web-base-url:http://localhost:3000}") String webBase) {
        this.jdbc=jdbc;this.crypto=crypto;this.clock=clock;
        URI origin=URI.create(webBase);
        if(origin.getHost()==null || origin.getUserInfo()!=null || origin.getQuery()!=null || origin.getFragment()!=null
            || !Set.of("https","http").contains(origin.getScheme())) throw new IllegalArgumentException("Invalid WEB_BASE_URL");
        redirectUri=webBase.replaceAll("/+$","")+"/hr/company/google/callback";
    }
    private static void admin(AuthPrincipal actor) {
        if(actor==null || actor.getRole()!=Role.ADMIN)throw new ForbiddenException("Chỉ Admin được cấu hình Google OAuth.");
    }
    public SettingsView get(AuthPrincipal actor) { admin(actor);return view(row(false)); }
    private Map<String,Object> row(boolean lock) {
        return jdbc.queryForMap("select * from recruitment.google_oauth_settings where id=1"+(lock?" for update":""));
    }
    public SettingsView publicStatus(){return view(row(false));}
    private SettingsView view(Map<String,Object> row) {
        boolean hasSecret=row.get("secret_cipher")!=null;
        return new SettingsView(Boolean.TRUE.equals(row.get("enabled")),(String)row.get("client_id"),hasSecret,
            crypto.configured() && hasSecret && row.get("client_id")!=null,redirectUri,
            ((Number)row.get("revision")).longValue(),((Number)row.get("credential_generation")).longValue(),timestamp(row.get("updated_at")));
    }
    @Transactional
    public SettingsView update(AuthPrincipal actor,UpdateSettings request) {
        admin(actor); var row=row(true);
        long revision=((Number)row.get("revision")).longValue(),generation=((Number)row.get("credential_generation")).longValue();
        if(revision!=request.expectedRevision())throw new ConflictException("Cấu hình đã thay đổi. Vui lòng tải lại.");
        String id=request.clientId()==null?null:request.clientId().trim();if(id!=null&&id.isEmpty())id=null;
        boolean changed=!Objects.equals(id,row.get("client_id"));
        String secret=request.clientSecret();
        String ciphertext=(String)row.get("secret_cipher");
        if(changed && (secret==null||secret.isBlank()) && id!=null)throw new BadRequestException("Cần nhập Client Secret khi đổi Client ID.");
        if(secret!=null&&!secret.isBlank())ciphertext=crypto.encrypt(secret,"platform-google-oauth");
        if(request.enabled() && (id==null||ciphertext==null||!crypto.configured()))throw new BadRequestException("Cần cấu hình đầy đủ Google OAuth và khóa mã hóa.");
        jdbc.update("""
            update recruitment.google_oauth_settings set enabled=?,client_id=?,secret_cipher=?,revision=?,
            credential_generation=?,updated_at=?,updated_by=? where id=1
            """,request.enabled(),id,ciphertext,revision+1,generation+(changed?1:0),java.sql.Timestamp.from(clock.instant()),actor.getUserId());
        audit(actor.getUserId(),null,"PLATFORM_UPDATED",revision+1);
        return view(row(false));
    }
    public Credentials credentials() {
        var row=row(false);
        if(!Boolean.TRUE.equals(row.get("enabled")) || !view(row).ready()) throw notConfigured();
        return new Credentials((String)row.get("client_id"),crypto.decrypt((String)row.get("secret_cipher"),"platform-google-oauth"),
            redirectUri,((Number)row.get("revision")).longValue(),((Number)row.get("credential_generation")).longValue());
    }
    public void lockAndCheck(long generation) {
        var row=jdbc.queryForMap("select enabled,credential_generation from recruitment.google_oauth_settings where id=1 for share");
        if(!Boolean.TRUE.equals(row.get("enabled")) || ((Number)row.get("credential_generation")).longValue()!=generation)throw notConfigured();
    }
    public void audit(UUID actor,UUID company,String event,long version) {
        jdbc.update("insert into recruitment.google_oauth_audit(id,actor_id,company_id,event,version,created_at) values(?,?,?,?,?,?)",
            UUID.randomUUID(),actor,company,event,version,java.sql.Timestamp.from(clock.instant()));
    }
    public static com.rikkei.jobs.recruitment.config.RecruitmentDependencyException notConfigured(){
        return new com.rikkei.jobs.recruitment.config.RecruitmentDependencyException(409,"GOOGLE_NOT_CONFIGURED","Google OAuth chưa sẵn sàng. Vui lòng liên hệ Admin.");
    }
    static String timestamp(Object value){
        if(value==null)return null;
        return (value instanceof java.time.OffsetDateTime time?time.toInstant():((java.sql.Timestamp)value).toInstant()).toString();
    }
}
