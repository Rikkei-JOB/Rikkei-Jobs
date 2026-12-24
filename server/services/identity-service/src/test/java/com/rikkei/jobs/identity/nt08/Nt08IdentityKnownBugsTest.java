package com.rikkei.jobs.identity.nt08;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atMost;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.nt08.Nt08Security;
import com.rikkei.jobs.identity.client.LmsClient;
import com.rikkei.jobs.identity.entity.User;
import com.rikkei.jobs.identity.repository.PasswordResetTokenRepository;
import com.rikkei.jobs.identity.repository.UserRepository;
import com.rikkei.jobs.identity.service.MailService;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;

/**
 * NT-08: tái hiện lỗi đã ghi trong docs/bugs.md (tag {@code nt08-bug}, không chạy trong CI).
 * Cấu hình giống {@link Nt08IdentitySecurityTest} để dùng chung Spring context.
 */
@Tag("nt08-bug")
@SpringBootTest(properties = {
    "spring.datasource.url=jdbc:h2:mem:nt08_identity;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.datasource.driver-class-name=org.h2.Driver",
    "spring.datasource.username=sa",
    "spring.datasource.password=",
    "app.jwt.secret=" + Nt08Security.TEST_SECRET,
    "app.dev-data.enabled=false",
    "app.lms.base-url=http://localhost:0",
    "app.mail.enabled=false"
})
@AutoConfigureMockMvc
class Nt08IdentityKnownBugsTest {

    static final String EMAIL = "hr-nt08@company.test";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserRepository users;
    @Autowired PasswordResetTokenRepository resetTokens;
    @Autowired PasswordEncoder encoder;
    @MockBean LmsClient lms;
    @MockBean MailService mail;

    @BeforeEach
    void seed() {
        resetTokens.deleteAll();
        users.deleteAll();
        User hr = new User();
        hr.setEmail(EMAIL);
        hr.setFullName("HR NT08");
        hr.setRole(Role.HR);
        hr.setPasswordHash(encoder.encode("Dung-mat-khau-1"));
        users.save(hr);
    }

    String login(String email) throws Exception {
        String response = mvc.perform(post("/auth/login").contentType("application/json")
                .content("{\"email\":\"" + email + "\",\"password\":\"sai-mat-khau\"}"))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return json.readTree(response).path("code").asText();
    }

    /**
     * BUG-08: sai mật khẩu 5 lần thì email có thật chuyển sang ACCOUNT_LOCKED, email không có vẫn INVALID_CREDENTIALS.
     * Kẻ dò chỉ cần thử 6 lần mỗi email là biết email nào đã đăng ký. Mong đợi: hai trường hợp trả giống nhau.
     */
    @Test
    void bug08LockoutRevealsWhichEmailsExist() throws Exception {
        String existing = null;
        String missing = null;
        for (int i = 0; i < 6; i++) {
            existing = login(EMAIL);
            missing = login("khong-ton-tai@company.test");
        }
        assertThat(existing).as("phản hồi cho email có thật").isEqualTo(missing);
    }

    /**
     * BUG-09: quên mật khẩu không giới hạn: gọi 20 lần gửi 20 thư, 20 link đặt lại cùng còn hiệu lực.
     * Mong đợi: giới hạn tần suất (ví dụ 3 lần / 15 phút) và huỷ link cũ khi phát link mới.
     */
    @Test
    void bug09ForgotPasswordIsNotThrottled() throws Exception {
        for (int i = 0; i < 20; i++) {
            mvc.perform(post("/auth/forgot-password").contentType("application/json")
                .content("{\"email\":\"" + EMAIL + "\"}"));
        }
        verify(mail, atMost(3)).sendPasswordReset(eq(EMAIL), anyString(), anyString(), anyLong());
        long active = resetTokens.findAll().stream().filter(t -> t.getUsedAt() == null).count();
        assertThat(active).as("số link đặt lại còn hiệu lực").isLessThanOrEqualTo(1);
    }
}
