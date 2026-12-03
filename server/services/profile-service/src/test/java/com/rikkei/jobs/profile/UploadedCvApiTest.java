package com.rikkei.jobs.profile;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.jwt.JwtUtils;
import com.rikkei.jobs.common.config.security.principle.Role;
import java.io.ByteArrayOutputStream;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:uploaded_cv;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
    "spring.datasource.username=sa", "spring.datasource.password=",
    "app.jwt.secret=test_secret_test_secret_test_secret_test_secret", "logging.level.root=WARN", "debug=false",
    "app.profile.files-dir=target/uploaded-cv-test-files"
})
@AutoConfigureMockMvc
class UploadedCvApiTest {
    @Autowired MockMvc mvc;
    @Autowired JwtUtils jwt;
    @Autowired ObjectMapper json;
    String bearer;
    byte[] pdf;

    @BeforeEach void setup() throws Exception {
        bearer = token(Role.CANDIDATE);
        try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage()); document.save(output); pdf = output.toByteArray();
        }
    }

    @Test void savesListsAndResolvesOriginalBytesForApplication() throws Exception {
        var saved = save("CV Nguyễn.pdf", pdf);
        String id = saved.get("id").asText();
        assertThat(saved.get("name").asText()).isEqualTo("CV Nguyễn.pdf");
        assertThat(saved.get("sizeBytes").asLong()).isEqualTo(pdf.length);
        mvc.perform(get("/profile/uploaded-cvs").header("Authorization", bearer))
            .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "private, no-store"))
            .andExpect(jsonPath("$[0].id").value(id));
        mvc.perform(get("/profile/cvs/" + id + "/pdf").header("Authorization", bearer))
            .andExpect(status().isOk()).andExpect(content().contentType("application/pdf"))
            .andExpect(content().bytes(pdf)).andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @Test void libraryIsPrivateAndDeletedSourceNoLongerResolves() throws Exception {
        String id = save("cv.pdf", pdf).get("id").asText();
        String other = token(Role.CANDIDATE);
        mvc.perform(get("/profile/uploaded-cvs").header("Authorization", other)).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/profile/cvs/" + id + "/pdf").header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(delete("/profile/uploaded-cvs/" + id).header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(get("/profile/uploaded-cvs").header("Authorization", token(Role.HR))).andExpect(status().isForbidden());
        mvc.perform(get("/profile/uploaded-cvs")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/profile/uploaded-cvs/" + id).header("Authorization", bearer)).andExpect(status().isNoContent());
        mvc.perform(get("/profile/cvs/" + id + "/pdf").header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/profile/uploaded-cvs").header("Authorization", bearer)).andExpect(jsonPath("$").isEmpty());
    }

    @Test void genericPdfIsNotASavedCv() throws Exception {
        String body = mvc.perform(multipart("/files").file(file("certificate.pdf", pdf)).header("Authorization", bearer))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String url = json.readTree(body).get("url").asText();
        String id = url.substring(url.lastIndexOf('/') + 1);
        mvc.perform(get("/profile/uploaded-cvs").header("Authorization", bearer)).andExpect(jsonPath("$").isEmpty());
        mvc.perform(get("/profile/cvs/" + id + "/pdf").header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(delete("/profile/uploaded-cvs/" + id).header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/files/" + id).header("Authorization", bearer)).andExpect(content().bytes(pdf));
    }

    @Test void rejectsInvalidEmptyOversizeAndEncryptedDocumentsWithoutSaving() throws Exception {
        for (byte[] invalid : new byte[][] {new byte[0], "%PDF-not-a-document".getBytes(), new byte[]{(byte)0x89,0x50,0x4e,0x47,0x0d,0x0a,0x1a,0x0a}}) {
            mvc.perform(multipart("/profile/uploaded-cvs").file(file("fake.pdf", invalid)).header("Authorization", bearer))
                .andExpect(status().isBadRequest());
        }
        mvc.perform(multipart("/profile/uploaded-cvs").file(file("huge.pdf", new byte[5242881])).header("Authorization", bearer))
            .andExpect(status().isPayloadTooLarge());
        byte[] encrypted;
        try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            document.protect(new org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy("owner", "secret", new org.apache.pdfbox.pdmodel.encryption.AccessPermission()));
            document.save(output); encrypted = output.toByteArray();
        }
        mvc.perform(multipart("/profile/uploaded-cvs").file(file("locked.pdf", encrypted)).header("Authorization", bearer))
            .andExpect(status().isBadRequest());
        mvc.perform(get("/profile/uploaded-cvs").header("Authorization", bearer)).andExpect(jsonPath("$").isEmpty());
    }

    @Test void normalizesPathsControlCharactersAndLongUnicodeNames() throws Exception {
        var saved = save("C:\\fakepath\\CV Nguyễn\r\n.pdf", pdf);
        assertThat(saved.get("name").asText()).isEqualTo("CV Nguyễn.pdf");
        assertThat(save("á".repeat(270) + ".pdf", pdf).get("name").asText()).hasSizeLessThanOrEqualTo(255).endsWith(".pdf");
    }

    private String token(Role role) { return "Bearer " + jwt.generateJwtToken(UUID.randomUUID(), role, null); }
    private MockMultipartFile file(String name, byte[] bytes) { return new MockMultipartFile("file", name, "application/pdf", bytes); }
    private JsonNode save(String name, byte[] bytes) throws Exception {
        return json.readTree(mvc.perform(multipart("/profile/uploaded-cvs").file(file(name, bytes)).header("Authorization", bearer))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8));
    }
}
