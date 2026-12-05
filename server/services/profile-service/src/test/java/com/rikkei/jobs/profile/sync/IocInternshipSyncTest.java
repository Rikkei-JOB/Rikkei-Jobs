package com.rikkei.jobs.profile.sync;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.profile.entity.*;
import com.rikkei.jobs.profile.service.sync.SyncService;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:tt01;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.sync.retry-backoff=0ms", "app.sync.nightly-cron=-", "app.sync.on-open-enabled=false",
    "logging.level.root=WARN"
})
@AutoConfigureMockMvc
class IocInternshipSyncTest {
    static final UUID USER = UUID.fromString("71000000-0000-0000-0000-000000000001");
    static final UUID OTHER = UUID.fromString("71000000-0000-0000-0000-000000000002");
    static final UUID SEED = UUID.fromString("30000000-0000-0000-0000-000000000001");
    static volatile List<Map<String,Object>> pm = List.of();
    static volatile boolean down;
    static final HttpServer MOCK = start();
    @Autowired SyncService sync;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired ObjectMapper json;

    static HttpServer start() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", exchange -> {
                boolean failed = down;
                Object body = exchange.getRequestURI().getPath().startsWith("/pm/") ? pm : List.of();
                byte[] bytes = new ObjectMapper().writeValueAsBytes(body);
                exchange.getResponseHeaders().set("Content-Type","application/json");
                exchange.sendResponseHeaders(failed ? 503 : 200, bytes.length);
                exchange.getResponseBody().write(bytes);
                exchange.close();
            });
            server.start(); return server;
        } catch (Exception e) { throw new ExceptionInInitializerError(e); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("app.sync.base-url", () -> "http://127.0.0.1:" + MOCK.getAddress().getPort());
    }
    @AfterAll static void stop() { MOCK.stop(0); }
    @BeforeEach void setup() {
        down = false;
        jdbc.execute("CREATE TABLE IF NOT EXISTS public.users (id UUID PRIMARY KEY, email VARCHAR(255), full_name VARCHAR(255), role VARCHAR(20), lms_user_id VARCHAR(100), status VARCHAR(10))");
        jdbc.update("DELETE FROM public.users");
        jdbc.update("INSERT INTO public.users VALUES (?, 'candidate1@test.local', 'Candidate 1', 'CANDIDATE', 'lms-sv-001', 'ACTIVE')", USER);
        jdbc.update("INSERT INTO public.users VALUES (?, 'candidate2@test.local', 'Candidate 2', 'CANDIDATE', 'lms-sv-002', 'ACTIVE')", OTHER);
        // Allow this test to exercise the pre-migration RED state as well.
        for (String table : List.of("portfolio_media","portfolio_projects","internship_tasks","internships",
                "manual_overrides","skill_evidences","skill_scores","external_records","sync_runs","skill_profile_states","candidate_profiles")) {
            if (jdbc.queryForObject("SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='profile' AND table_name=?", Integer.class, table) > 0)
                jdbc.update("DELETE FROM profile." + table);
        }
        pm = List.of(period());
    }
    static Map<String,Object> task(String id, String title, String at) {
        var t = new LinkedHashMap<String,Object>();
        t.put("taskId",id); t.put("title",title); t.put("acceptedScore",8.5); t.put("acceptedAt",at); return t;
    }
    static Map<String,Object> period() {
        var p = new LinkedHashMap<String,Object>();
        p.put("batchId","IOC-JB-2026-09"); p.put("batchName","IOC Java Backend 09/2026");
        p.put("groupName","Nhóm 2"); p.put("topicCode","JAVA_BACKEND"); p.put("topicName","Hệ thống đặt lịch phòng họp");
        p.put("mentorEmail","mentor1@rikkeijobs.test"); p.put("startDate","2026-09-07"); p.put("endDate","2026-10-30");
        p.put("finalScore",8.5);
        p.put("tasks",List.of(task("T1","API đặt phòng","2026-09-25T17:00:00+07:00"),
            task("T2","Phân quyền","2026-10-09T17:00:00+07:00"), task("T3","Báo cáo","2026-10-23T17:00:00+07:00")));
        return p;
    }
    void run() { assertThat(sync.syncNow(USER, SyncTrigger.MANUAL, OTHER).getStatus()).isEqualTo(SyncStatus.SUCCESS); }
    int count(String table) { return jdbc.queryForObject("SELECT COUNT(*) FROM profile."+table,Integer.class); }
    String token(UUID id, Role role) { return "Bearer "+jwt.generateJwtToken(id,role,null); }
    List<Map<String,Object>> rows(String table) { return jdbc.queryForList("SELECT * FROM profile."+table); }

    @Test void syncCreatesOnePeriodThreeTasksOneProjectAndThreeScaledEvidencesWithoutDuplicates() {
        run();
        assertThat(count("internships")).isEqualTo(1); assertThat(count("internship_tasks")).isEqualTo(3);
        assertThat(count("portfolio_projects")).isEqualTo(1); assertThat(count("skill_evidences")).isEqualTo(3);
        var periodId = rows("internships").getFirst().get("id");
        var projectId = rows("portfolio_projects").getFirst().get("id");
        var taskIds = rows("internship_tasks").stream().map(r -> r.get("id")).toList();
        run();
        assertThat(rows("internships").getFirst().get("id")).isEqualTo(periodId);
        assertThat(rows("portfolio_projects").getFirst().get("id")).isEqualTo(projectId);
        assertThat(rows("internship_tasks").stream().map(r -> r.get("id")).toList()).containsExactlyInAnyOrderElementsOf(taskIds);
        assertThat(count("portfolio_projects")).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT score FROM profile.skill_evidences", java.math.BigDecimal.class))
            .allSatisfy(score -> assertThat(score).isEqualByComparingTo("85"));
        pm.getFirst().put("finalScore",9);
        run();
        assertThat(jdbc.queryForList("SELECT score FROM profile.skill_evidences", java.math.BigDecimal.class))
            .hasSize(3).allSatisfy(score -> assertThat(score).isEqualByComparingTo("90"));
    }
    @Test void pendingFinalizedThenRevokedScoreControlsEvidenceOnly() {
        pm.getFirst().put("finalScore",null); run();
        assertThat(count("internships")).isEqualTo(1); assertThat(count("portfolio_projects")).isEqualTo(1);
        assertThat(count("skill_evidences")).isZero(); assertThat(count("external_records")).isZero();
        pm.getFirst().put("finalScore",8.5); run(); assertThat(count("skill_evidences")).isEqualTo(3);
        pm.getFirst().put("finalScore",null); run();
        assertThat(rows("internships").getFirst().get("final_score")).isNull();
        assertThat(count("skill_evidences")).isZero();
        assertThat(rows("external_records").getFirst().get("verified")).isEqualTo(false);
    }
    @Test void topicChangeRetiresOldEvidenceAndUnknownOrMissingTopicDoesNotHideInternship() {
        run(); pm.getFirst().put("topicCode","UNMAPPED"); run();
        assertThat(count("skill_evidences")).isZero(); assertThat(count("portfolio_projects")).isEqualTo(1);
        pm.getFirst().put("topicCode","JAVA_BACKEND"); run(); assertThat(count("skill_evidences")).isEqualTo(3);
        pm.getFirst().remove("topicCode"); run(); assertThat(count("skill_evidences")).isZero();
    }
    @Test void taskRenameRemovalAndUnacceptedTasksHaveCorrectCount() throws Exception {
        run();
        pm.getFirst().put("tasks",List.of(task("T1","Tên mới","2026-09-25T17:00:00+07:00"),task("T4","Chưa nghiệm thu",null)));
        run(); assertThat(count("internship_tasks")).isEqualTo(2);
        mvc.perform(get("/profiles/me/internships").header("Authorization",token(USER,Role.CANDIDATE)))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].acceptedTaskCount").value(1));
    }
    @Test void failedSourceOrMalformedSnapshotOrInvalidScoreRollsBackAllChanges() {
        run(); var before = rows("portfolio_projects").getFirst().get("name");
        down=true;
        assertThat(sync.syncNow(USER,SyncTrigger.MANUAL,OTHER).getStatus()).isEqualTo(SyncStatus.FAILED);
        down=false; pm.getFirst().put("topicName","Không được ghi"); pm.getFirst().put("tasks","broken");
        assertThat(sync.syncNow(USER,SyncTrigger.MANUAL,OTHER).getStatus()).isEqualTo(SyncStatus.FAILED);
        assertThat(rows("portfolio_projects").getFirst().get("name")).isEqualTo(before);
        pm=List.of(period()); pm.getFirst().put("finalScore",11);
        assertThat(sync.syncNow(USER,SyncTrigger.MANUAL,OTHER).getStatus()).isEqualTo(SyncStatus.FAILED);
        assertThat(count("internship_tasks")).isEqualTo(3);
    }
    @Test void missingDatesUseStableFinalizationTimestampEvenIfScoreChanges() {
        pm.getFirst().remove("endDate"); pm.getFirst().put("tasks",List.of());
        Instant before=Instant.now().minusSeconds(1); run();
        var recorded=jdbc.queryForObject("SELECT recorded_at FROM profile.external_records",java.time.OffsetDateTime.class);
        assertThat(recorded.toInstant()).isAfter(before);
        pm.getFirst().put("finalScore",9); run();
        assertThat(jdbc.queryForObject("SELECT recorded_at FROM profile.external_records",java.time.OffsetDateTime.class)).isEqualTo(recorded);
    }
    @Test void missingTaskIdIsSkippedAndEmptyResponseDoesNotDeleteHistoricalPeriod() {
        pm.getFirst().put("tasks",List.of(Map.of("title","Legacy task"))); run();
        assertThat(count("internship_tasks")).isZero();
        pm=List.of(); run(); assertThat(count("internships")).isEqualTo(1);
    }
    @Test void parallelSyncDoesNotDuplicate() {
        CompletableFuture.allOf(CompletableFuture.runAsync(this::run),CompletableFuture.runAsync(this::run)).join();
        assertThat(count("internships")).isEqualTo(1); assertThat(count("portfolio_projects")).isEqualTo(1);
        assertThat(count("internship_tasks")).isEqualTo(3); assertThat(count("skill_evidences")).isEqualTo(3);
    }
    @Test void withdrawingOneBatchDoesNotRevokeAnotherBatchWhoseCodeHasTheSameSuffix() {
        var a=period(); a.put("batchId","A");
        var b=period(); b.put("batchId","B:A");
        pm=List.of(a,b); run(); assertThat(count("skill_evidences")).isEqualTo(6);
        a.put("finalScore",null); run();
        assertThat(count("skill_evidences")).isEqualTo(3);
        assertThat(jdbc.queryForObject("SELECT verified FROM profile.external_records WHERE source_key='lms-sv-001:B:A'",Boolean.class)).isTrue();
    }
    @Test void unknownTopicHasNoPortfolioUntilNamedAndSourceZeroIsAValidScore() {
        pm.getFirst().put("topicName",null); pm.getFirst().put("finalScore",0); run();
        assertThat(count("internships")).isEqualTo(1); assertThat(count("portfolio_projects")).isZero();
        assertThat(jdbc.queryForList("SELECT score FROM profile.skill_evidences", java.math.BigDecimal.class))
            .hasSize(3).allSatisfy(score -> assertThat(score).isEqualByComparingTo("0"));
        pm.getFirst().put("topicName","Tên đề tài"); run(); assertThat(count("portfolio_projects")).isEqualTo(1);
    }
    @Test void apiEmptyPendingPrivacyAndRoles() throws Exception {
        mvc.perform(get("/profiles/me/internships")).andExpect(status().isUnauthorized());
        mvc.perform(get("/profiles/me/internships").header("Authorization",token(USER,Role.HR))).andExpect(status().isForbidden());
        mvc.perform(get("/profiles/me/internships").header("Authorization",token(OTHER,Role.CANDIDATE)))
            .andExpect(status().isOk()).andExpect(content().json("[]"));
        pm.getFirst().put("finalScore",null); run();
        mvc.perform(get("/profiles/me/internships").header("Authorization",token(USER,Role.CANDIDATE)))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].batchId").value("IOC-JB-2026-09"))
            .andExpect(jsonPath("$[0].acceptedTaskCount").value(3)).andExpect(jsonPath("$[0].finalScore").isEmpty());
        mvc.perform(get("/profiles/"+USER+"/internships").header("Authorization",token(OTHER,Role.HR))).andExpect(status().isNotFound());
        jdbc.update("INSERT INTO profile.candidate_profiles(user_id,full_name,email,program,class_code,course_name,visibility,updated_at) VALUES (?, 'Candidate', 'candidate@test.local','IT','K1','K25','PUBLIC', CURRENT_TIMESTAMP)",USER);
        jdbc.update("UPDATE profile.candidate_profiles SET consent_at=CURRENT_TIMESTAMP WHERE user_id=?", USER);
        mvc.perform(get("/profiles/"+USER+"/internships").header("Authorization",token(OTHER,Role.HR)))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].acceptedTaskCount").value(3));
        jdbc.update("UPDATE profile.candidate_profiles SET consent_withdrawn_at=CURRENT_TIMESTAMP WHERE user_id=?", USER);
        mvc.perform(get("/profiles/"+USER+"/internships").header("Authorization",token(OTHER,Role.HR))).andExpect(status().isNotFound());
        mvc.perform(get("/profiles/"+USER+"/internships").header("Authorization",token(USER,Role.CANDIDATE))).andExpect(status().isOk());
    }
    @Test void apiSortsNewestPeriodFirstAndMissingDateLast() throws Exception {
        var older=period(); older.put("batchId","OLD"); older.put("startDate","2025-01-01");
        var newer=period(); newer.put("batchId","NEW"); newer.put("startDate","2026-01-01");
        var undated=period(); undated.put("batchId","UNDATED"); undated.put("startDate",null);
        pm=List.of(undated,older,newer); run();
        mvc.perform(get("/profiles/me/internships").header("Authorization",token(USER,Role.CANDIDATE)))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].batchId").value("NEW"))
            .andExpect(jsonPath("$[1].batchId").value("OLD")).andExpect(jsonPath("$[2].batchId").value("UNDATED"));
    }
    @Test void manualScoreOverrideWinsResyncButCannotVerifyPendingInternship() throws Exception {
        run(); String recordId=rows("external_records").getFirst().get("id").toString();
        mvc.perform(put("/staff/external-records/"+recordId+"/override").header("Authorization",token(OTHER,Role.STAFF))
            .contentType(MediaType.APPLICATION_JSON).content("{\"field\":\"score\",\"value\":\"9.5\",\"reason\":\"Phúc khảo\"}"))
            .andExpect(status().isOk());
        pm.getFirst().put("finalScore",7); run();
        assertThat(jdbc.queryForObject("SELECT final_score FROM profile.internships",java.math.BigDecimal.class)).isEqualByComparingTo("7");
        assertThat(jdbc.queryForList("SELECT score FROM profile.skill_evidences", java.math.BigDecimal.class))
            .hasSize(3).allSatisfy(score -> assertThat(score).isEqualByComparingTo("95"));
        pm.getFirst().put("finalScore",null); run();
        mvc.perform(put("/staff/external-records/"+recordId+"/override").header("Authorization",token(OTHER,Role.STAFF))
            .contentType(MediaType.APPLICATION_JSON).content("{\"field\":\"score\",\"value\":\"8\",\"reason\":\"Chờ chốt\"}"))
            .andExpect(status().isOk());
        assertThat(count("skill_evidences")).isZero();
    }
    @Test void exactLegacySeedEvidenceIsRetiredAndCustomSeedRoleIsPreserved() {
        jdbc.update("INSERT INTO profile.external_records(id,user_id,source,source_code,source_ref,title,score,score_max,recorded_at,verified) VALUES (?,?,'PM','API_BACKEND','IOC-JB-2026-09-task-api','Seed task',90,100,CURRENT_TIMESTAMP,true)",UUID.randomUUID(),USER);
        jdbc.update("INSERT INTO profile.portfolio_projects(id,user_id,source,internship_id,name,role,visible,sort_order) VALUES (?,?,'IOC',?,'Seed','Vai trò đã sửa',true,0)",UUID.randomUUID(),USER,SEED);
        run();
        assertThat(rows("portfolio_projects").getFirst().get("role")).isEqualTo("Vai trò đã sửa");
        assertThat(jdbc.queryForObject("SELECT verified FROM profile.external_records WHERE source_ref='IOC-JB-2026-09-task-api'",Boolean.class)).isFalse();
        assertThat(count("skill_evidences")).isEqualTo(3);
    }
    @Test void candidatePresentationAndSeedProjectSurviveSyncAndGroupChanges() throws Exception {
        var projectId=UUID.randomUUID(); var mediaId=UUID.randomUUID();
        jdbc.update("INSERT INTO profile.portfolio_projects(id,user_id,source,internship_id,name,role,description,visible,sort_order) VALUES (?,?,'IOC',?,'Seed','Backend Developer','Keep description',false,7)",projectId,USER,SEED);
        jdbc.update("INSERT INTO profile.portfolio_media(id,project_id,type,url,created_at) VALUES (?,?,'EVIDENCE','https://example.test/proof',CURRENT_TIMESTAMP)",mediaId,projectId);
        run();
        var p=rows("portfolio_projects").getFirst(); assertThat(count("portfolio_projects")).isEqualTo(1);
        assertThat(p.get("id")).isEqualTo(projectId); assertThat(p.get("role")).isEqualTo("Thực tập sinh – Nhóm 2");
        pm.getFirst().put("groupName","Nhóm 3"); run();
        assertThat(rows("portfolio_projects").getFirst().get("role")).isEqualTo("Thực tập sinh – Nhóm 3");
        mvc.perform(put("/profiles/me/portfolio/"+projectId).header("Authorization",token(USER,Role.CANDIDATE))
            .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Ignored\",\"role\":\"\",\"description\":\"My description\",\"visible\":false}"))
            .andExpect(status().isOk());
        pm.getFirst().put("groupName","Nhóm 4"); pm.getFirst().put("topicName","Đề tài mới"); run();
        p=rows("portfolio_projects").getFirst();
        assertThat(p.get("role")).isNull(); assertThat(p.get("description")).isEqualTo("My description");
        assertThat(p.get("name")).isEqualTo("Đề tài mới"); assertThat(p.get("visible")).isEqualTo(false);
        assertThat(p.get("sort_order")).isEqualTo(7); assertThat(count("portfolio_media")).isEqualTo(1);
    }
}
