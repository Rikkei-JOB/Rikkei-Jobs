package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.common.config.exception.*;
import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.config.*;
import jakarta.validation.constraints.*;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class CompanyGoogleConnectionService {
    public record AuthorizeRequest(@Min(0) long expectedVersion,@NotNull Mode mode,boolean confirmReplace) {}
    public enum Mode { CONNECT, RECONNECT, REPLACE }
    public record CompleteRequest(@NotBlank @Size(max=8192) String code,@NotBlank @Size(max=128) String state) {
        @Override public String toString(){return "Google OAuth completion [redacted]";}
    }
    public record DisconnectRequest(@Min(0) long expectedVersion,boolean confirm) {}
    public record ConnectionView(String status,String email,long version,String connectedAt,String updatedAt,boolean canDisconnect) {}
    public record AuthorizationView(String authorizationUrl,String state,String expiresAt) {}
    public record Snapshot(UUID companyId,UUID connectionId,String googleSub,String refreshToken,long version,
                           GoogleOAuthSettingsService.Credentials settings) {
        @Override public String toString(){return "Company Google credential snapshot [redacted]";}
    }
    private final JdbcTemplate jdbc;
    private final GoogleOAuthCrypto crypto;
    private final GoogleOAuthSettingsService settings;
    private final GoogleOAuthClient google;
    private final HrAccountStatusClient accounts;
    private final Clock clock;
    private final TransactionTemplate tx;
    private final SecureRandom random=new SecureRandom();
    public CompanyGoogleConnectionService(JdbcTemplate jdbc,GoogleOAuthCrypto crypto,GoogleOAuthSettingsService settings,
        GoogleOAuthClient google,HrAccountStatusClient accounts,Clock clock,PlatformTransactionManager manager){
        this.jdbc=jdbc;this.crypto=crypto;this.settings=settings;this.google=google;this.accounts=accounts;this.clock=clock;tx=new TransactionTemplate(manager);
    }
    private UUID hr(AuthPrincipal actor){
        if(actor==null||actor.getRole()!=Role.HR||actor.getCompanyId()==null)throw new ForbiddenException("Chỉ HR được quản lý kết nối của công ty mình.");
        if(accounts.state(actor.getUserId(),actor.getCompanyId())!=HrAccountStatusClient.State.ACTIVE)throw new ForbiddenException("Tài khoản HR không còn hoạt động.");
        return actor.getCompanyId();
    }
    private Optional<Map<String,Object>> row(UUID company,boolean lock){
        return jdbc.queryForList("select * from recruitment.company_google_connections where company_id=?"+(lock?" for update":""),company).stream().findFirst();
    }
    private static long version(Optional<Map<String,Object>> row){return row.map(r->((Number)r.get("version")).longValue()).orElse(0L);}
    private static void expected(long actual,long expected){if(actual!=expected)throw new ConflictException("Kết nối đã thay đổi. Vui lòng tải lại.");}
    public ConnectionView status(AuthPrincipal actor){
        UUID company=hr(actor);var row=row(company,false);var platform=settings.publicStatus();
        String state=row.map(r->(String)r.get("status")).orElse("NOT_CONNECTED");
        if("DISCONNECTED".equals(state))state="NOT_CONNECTED";
        if(!platform.enabled()||!platform.ready())state="PLATFORM_DISABLED";
        else if(row.isPresent() && !"DISCONNECTED".equals(row.get().get("status"))
            && ((Number)row.get().get("config_generation")).longValue()!=platform.credentialGeneration())state="RECONNECT_REQUIRED";
        return new ConnectionView(state,row.map(r->(String)r.get("email")).orElse(null),version(row),
            row.map(r->GoogleOAuthSettingsService.timestamp(r.get("connected_at"))).orElse(null),row.map(r->GoogleOAuthSettingsService.timestamp(r.get("updated_at"))).orElse(null),
            row.isPresent()&&!"DISCONNECTED".equals(row.get().get("status")));
    }
    public AuthorizationView authorize(AuthPrincipal actor,AuthorizeRequest request){
        UUID company=hr(actor);var config=settings.credentials();
        String state=nonce(),verifier=nonce()+nonce();String hash=hash(state);
        Instant now=clock.instant(),expires=now.plusSeconds(600);
        tx.executeWithoutResult(status->{
            settings.lockAndCheck(config.generation());
            if(settings.credentials().revision()!=config.revision())throw new ConflictException("Cấu hình Google đã thay đổi.");
            var connection=row(company,true);expected(version(connection),request.expectedVersion());
            boolean connected=connection.isPresent()&&!"DISCONNECTED".equals(connection.get().get("status"));
            if(connected && (request.mode()==Mode.CONNECT||!request.confirmReplace()))throw new ConflictException("Cần xác nhận thay đổi tài khoản Google hiện tại.");
            jdbc.update("""
                insert into recruitment.google_oauth_attempts(state_hash,actor_id,company_id,expected_version,config_revision,
                config_generation,verifier_cipher,status,expires_at,created_at) values(?,?,?,?,?,?,?,'PENDING',?,?)
                """,hash,actor.getUserId(),company,request.expectedVersion(),config.revision(),config.generation(),
                crypto.encrypt(verifier,"attempt:"+company+":"+hash),java.sql.Timestamp.from(expires),java.sql.Timestamp.from(now));
        });
        String challenge;
        try{challenge=Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));}
        catch(NoSuchAlgorithmException ex){throw new IllegalStateException();}
        String url="https://accounts.google.com/o/oauth2/v2/auth?client_id="+encode(config.clientId())+"&redirect_uri="+encode(config.redirectUri())
            +"&response_type=code&access_type=offline&prompt=consent%20select_account&scope="+encode("https://www.googleapis.com/auth/meetings.space.created openid email")
            +"&state="+state+"&code_challenge_method=S256&code_challenge="+challenge;
        return new AuthorizationView(url,state,expires.toString());
    }
    public ConnectionView complete(AuthPrincipal actor,CompleteRequest request){
        UUID company=hr(actor);String hash=hash(request.state());
        Map<String,Object> attempt=tx.execute(status->{
            var rows=jdbc.queryForList("select * from recruitment.google_oauth_attempts where state_hash=? for update",hash);
            if(rows.isEmpty())throw badState();var value=rows.getFirst();
            if(!actor.getUserId().equals(value.get("actor_id"))||!company.equals(value.get("company_id"))
                ||!"PENDING".equals(value.get("status"))||!instant(value.get("expires_at")).isAfter(clock.instant()))throw badState();
            settings.lockAndCheck(((Number)value.get("config_generation")).longValue());
            if(settings.credentials().revision()!=((Number)value.get("config_revision")).longValue())throw new ConflictException("Cấu hình Google đã thay đổi. Vui lòng kết nối lại.");
            expected(version(row(company,true)),((Number)value.get("expected_version")).longValue());
            jdbc.update("update recruitment.google_oauth_attempts set status='EXCHANGING' where state_hash=?",hash);return value;
        });
        try{
            var config=settings.credentials();
            var tokens=google.exchange(request.code(),crypto.decrypt((String)attempt.get("verifier_cipher"),"attempt:"+company+":"+hash),config.redirectUri(),config);
            if(tokens.refreshToken()==null||tokens.refreshToken().isBlank())throw new GoogleOAuthClient.OAuthFailure(false);
            if(tokens.scope()==null||!Arrays.asList(tokens.scope().split("\\s+")).contains("https://www.googleapis.com/auth/meetings.space.created"))
                throw new GoogleOAuthClient.OAuthFailure(false);
            var identity=google.userInfo(tokens.accessToken());if(!identity.verified())throw new GoogleOAuthClient.OAuthFailure(false);
            hr(actor);
            return tx.execute(status->{
                settings.lockAndCheck(((Number)attempt.get("config_generation")).longValue());
                if(settings.credentials().revision()!=((Number)attempt.get("config_revision")).longValue())throw new ConflictException("Cấu hình Google đã thay đổi.");
                var previous=row(company,true);long expected=((Number)attempt.get("expected_version")).longValue();expected(version(previous),expected);
                UUID connection=UUID.randomUUID();String encrypted=crypto.encrypt(tokens.refreshToken(),aad(company,connection));
                Instant savedAt=clock.instant();
                int saved=jdbc.update("""
                    insert into recruitment.company_google_connections(company_id,connection_id,google_sub,email,refresh_cipher,status,version,config_generation,connected_at,updated_at)
                    values(?,?,?,?,?,'CONNECTED',?,?,?,?)
                    on conflict(company_id) do update set connection_id=excluded.connection_id,google_sub=excluded.google_sub,email=excluded.email,
                    refresh_cipher=excluded.refresh_cipher,status='CONNECTED',version=excluded.version,config_generation=excluded.config_generation,
                    connected_at=excluded.connected_at,updated_at=excluded.updated_at
                    where company_google_connections.version=?
                    """,company,connection,identity.sub(),identity.email(),encrypted,expected+1,config.generation(),
                    java.sql.Timestamp.from(savedAt),java.sql.Timestamp.from(savedAt),expected);
                if(saved!=1)throw new ConflictException("Kết nối đã thay đổi. Vui lòng tải lại.");
                jdbc.update("update recruitment.google_oauth_attempts set status='SUCCEEDED',verifier_cipher='' where state_hash=?",hash);
                settings.audit(actor.getUserId(),company,"CONNECTED",expected+1);
                String now=savedAt.toString();
                return new ConnectionView("CONNECTED",identity.email(),expected+1,now,now,true);
            });
        }catch(DataIntegrityViolationException ex){failed(hash);throw new ConflictException("Tài khoản Google này đang được sử dụng. Vui lòng chọn tài khoản khác.");}
        catch(GoogleOAuthClient.OAuthFailure ex){failed(hash);throw unavailable();}
        catch(RuntimeException ex){failed(hash);throw ex;}
    }
    private void failed(String hash){jdbc.update("update recruitment.google_oauth_attempts set status='FAILED',verifier_cipher='' where state_hash=? and status='EXCHANGING'",hash);}
    public void disconnect(AuthPrincipal actor,DisconnectRequest request){
        UUID company=hr(actor);if(!request.confirm())throw new BadRequestException("Cần xác nhận ngắt kết nối.");
        tx.executeWithoutResult(status->{
            // Same config -> company lock order as booking finalization; disabling platform does not prevent disconnect.
            jdbc.queryForMap("select id from recruitment.google_oauth_settings where id=1 for share");
            var current=row(company,true);expected(version(current),request.expectedVersion());
            if(current.isEmpty())return;
            jdbc.update("update recruitment.company_google_connections set status='DISCONNECTED',refresh_cipher=null,version=version+1,updated_at=? where company_id=?",
                java.sql.Timestamp.from(clock.instant()),company);
            settings.audit(actor.getUserId(),company,"DISCONNECTED",request.expectedVersion()+1);
        });
    }
    public Snapshot snapshot(UUID company){
        var config=settings.credentials();var current=row(company,false).orElseThrow(CompanyGoogleConnectionService::notConnected);
        if(!"CONNECTED".equals(current.get("status"))||((Number)current.get("config_generation")).longValue()!=config.generation())throw notConnected();
        UUID id=(UUID)current.get("connection_id");
        return new Snapshot(company,id,(String)current.get("google_sub"),crypto.decrypt((String)current.get("refresh_cipher"),aad(company,id)),
            ((Number)current.get("version")).longValue(),config);
    }
    public void lockCurrent(Snapshot snapshot){
        settings.lockAndCheck(snapshot.settings().generation());
        var current=row(snapshot.companyId(),true).orElseThrow(CompanyGoogleConnectionService::notConnected);
        if(!"CONNECTED".equals(current.get("status"))||!snapshot.connectionId().equals(current.get("connection_id"))
            ||snapshot.version()!=((Number)current.get("version")).longValue())throw new ConflictException("Tài khoản Google đã thay đổi. Vui lòng liên hệ HR.");
    }
    public void reconnectRequired(Snapshot snapshot){
        jdbc.update("""
            update recruitment.company_google_connections set status='RECONNECT_REQUIRED',updated_at=?
            where company_id=? and connection_id=? and version=? and status='CONNECTED'
            """,java.sql.Timestamp.from(clock.instant()),snapshot.companyId(),snapshot.connectionId(),snapshot.version());
    }
    private static String aad(UUID company,UUID id){return "connection:"+company+":"+id;}
    private String nonce(){byte[] bytes=new byte[32];random.nextBytes(bytes);return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);}
    private static String hash(String state){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(state.getBytes(StandardCharsets.UTF_8)));}catch(Exception ex){throw new IllegalStateException();}}
    private static String encode(String value){return URLEncoder.encode(value,StandardCharsets.UTF_8);}
    private static Instant instant(Object value){return value instanceof OffsetDateTime time?time.toInstant():((java.sql.Timestamp)value).toInstant();}
    private static BadRequestException badState(){return new BadRequestException("Phiên cấp quyền không hợp lệ hoặc đã hết hạn. Vui lòng bắt đầu lại.");}
    public static RecruitmentDependencyException unavailable(){return new RecruitmentDependencyException(503,"GOOGLE_UNAVAILABLE","Không hoàn tất được cấp quyền Google. Vui lòng thử kết nối lại.");}
    public static RecruitmentDependencyException notConnected(){return new RecruitmentDependencyException(409,"GOOGLE_NOT_CONNECTED","Công ty chưa kết nối Google hoặc cần cấp quyền lại. Vui lòng liên hệ HR.");}
}
