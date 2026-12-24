package com.rikkei.jobs.profile;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={
    "spring.datasource.url=jdbc:h2:mem:tt02progress;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret",
    "app.profile.internal-service-key=tt02-internal", "app.sync.nightly-cron=-",
    "app.sync.on-open-enabled=false", "logging.level.root=WARN"
})
@AutoConfigureMockMvc
class InternshipProgressApiTest {
    @Autowired MockMvc mvc;
    @Test void requiresInternalKeyAndReturnsMissingSnapshotExplicitly() throws Exception {
        String body = """
            {"items":[{"userId":"72000000-0000-0000-0000-000000000001","batchId":"IOC-TT02"}]}
            """;
        mvc.perform(post("/internal/internships/progress").contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/internships/progress").header("X-Internal-Key","tt02-internal")
            .contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].available").value(false))
            .andExpect(jsonPath("$.items[0].acceptedTaskCount").value(nullValue()));
    }
}
