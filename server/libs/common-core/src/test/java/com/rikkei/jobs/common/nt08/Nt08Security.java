package com.rikkei.jobs.common.nt08;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.common.config.security.principle.Role;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.SecretKey;

/**
 * NT-08: công cụ test bảo mật dùng chung cho mọi service (đóng gói qua test-jar của common-core).
 *
 * <ul>
 *   <li>Token tấn công: hết hạn, ký bằng khoá khác, {@code alg: none}, sửa vai trò trong payload nhưng giữ chữ ký.</li>
 *   <li>{@link #assertNoContact}: duyệt cả cây JSON, không có khoá liên hệ (email, phone…) và không có chuỗi nào trông
 *       như email hay số điện thoại Việt Nam.</li>
 * </ul>
 */
public final class Nt08Security {

    /** Khoá JWT mà test của các service đang dùng ({@code app.jwt.secret}). */
    public static final String TEST_SECRET = "test_secret_test_secret_test_secret_test_secret";

    /** Tag JUnit của bộ test NT-08: {@code mvn test -Dgroups=nt08}. */
    public static final String TAG = "nt08";

    /** Chuỗi tấn công SQL đưa vào ô tìm kiếm; API phải trả 2xx/4xx, không 500, không trả thừa dữ liệu. */
    public static final List<String> SQL_INJECTION = List.of(
        "' OR '1'='1", "' OR 1=1--", "\"; DROP TABLE users;--", "%' OR '%'='", "_", "%", "\\", "1)) OR ((1=1");

    /** Chuỗi XSS lưu vào ô văn bản; backend lưu nguyên văn, frontend hiển thị dạng chữ. */
    public static final String XSS = "<script>alert('nt08')</script><img src=x onerror=alert(1)>";

    private static final Set<String> CONTACT_KEYS = Set.of("email", "phone", "phonenumber", "mobile",
        "contactemail", "contactphone", "candidateemail", "candidatephone");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern VN_PHONE = Pattern.compile("(?<![\\dA-Za-z-])(?:\\+?84|0)(?:[\\s.]?\\d){9}(?![\\dA-Za-z])");
    private static final ObjectMapper JSON = new ObjectMapper();

    private Nt08Security() {
    }

    public static String expiredToken(String secret, UUID userId, Role role, UUID companyId) {
        Date past = new Date(System.currentTimeMillis() - 60_000);
        return Jwts.builder().subject(userId.toString()).claim("role", role.name())
            .claims(companyId == null ? Map.of() : Map.of("companyId", companyId.toString()))
            .issuedAt(new Date(past.getTime() - 3_600_000)).expiration(past)
            .signWith(key(secret)).compact();
    }

    /** Ký bằng khoá khác khoá của hệ thống: chữ ký sai. */
    public static String forgedToken(UUID userId, Role role, UUID companyId) {
        return validToken("forged_secret_forged_secret_forged_secret_x", userId, role, companyId);
    }

    public static String validToken(String secret, UUID userId, Role role, UUID companyId) {
        Date now = new Date();
        return Jwts.builder().subject(userId.toString()).claim("role", role.name())
            .claims(companyId == null ? Map.of() : Map.of("companyId", companyId.toString()))
            .issuedAt(now).expiration(new Date(now.getTime() + 3_600_000))
            .signWith(key(secret)).compact();
    }

    /** {@code alg: none}, không có chữ ký. */
    public static String unsignedToken(UUID userId, Role role) {
        long now = System.currentTimeMillis() / 1000;
        String header = b64("{\"alg\":\"none\",\"typ\":\"JWT\"}");
        String payload = b64("{\"sub\":\"" + userId + "\",\"role\":\"" + role.name() + "\",\"iat\":" + now
            + ",\"exp\":" + (now + 3600) + "}");
        return header + "." + payload + ".";
    }

    /** Lấy token hợp lệ, đổi vai trò trong payload sang {@code role} nhưng giữ nguyên chữ ký cũ. */
    public static String tamperedRoleToken(String validToken, Role role) {
        String[] parts = validToken.split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
            .replaceFirst("\"role\":\"[A-Z]+\"", "\"role\":\"" + role.name() + "\"");
        return parts[0] + "." + b64(payload) + "." + parts[2];
    }

    /** Mọi biến thể token xấu kèm tên để in trong báo cáo test. */
    public static Map<String, String> badTokens(String secret, UUID userId, Role role, UUID companyId) {
        String valid = validToken(secret, userId, role, companyId);
        Map<String, String> tokens = new java.util.LinkedHashMap<>();
        tokens.put("hết hạn", expiredToken(secret, userId, role, companyId));
        tokens.put("ký bằng khoá khác", forgedToken(userId, role, companyId));
        tokens.put("alg none", unsignedToken(userId, role));
        tokens.put("sửa vai trò giữ chữ ký", tamperedRoleToken(valid, role == Role.ADMIN ? Role.STAFF : Role.ADMIN));
        tokens.put("sai định dạng", "abc.def");
        return tokens;
    }

    /** Body JSON không chứa khoá liên hệ nào có giá trị, và không chuỗi nào trông như email/số điện thoại. */
    public static void assertNoContact(String body) {
        assertThat(contactLeaks(body)).as("dữ liệu liên hệ bị lộ trong: %s", body).isEmpty();
    }

    public static List<String> contactLeaks(String body) {
        List<String> leaks = new ArrayList<>();
        if (body == null || body.isBlank()) {
            return leaks;
        }
        try {
            scan(JSON.readTree(body), "$", leaks);
        } catch (java.io.IOException e) {
            scanText(body, "$", leaks);
        }
        return leaks;
    }

    /** Dùng cho nội dung không phải JSON (ô Excel, dòng CSV…). */
    public static List<String> textLeaks(String text, String where) {
        List<String> leaks = new ArrayList<>();
        scanText(text, where, leaks);
        return leaks;
    }

    private static void scan(JsonNode node, String path, List<String> leaks) {
        if (node.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                String key = field.getKey().toLowerCase(Locale.ROOT);
                JsonNode value = field.getValue();
                if (CONTACT_KEYS.contains(key) && !value.isNull() && !(value.isTextual() && value.asText().isBlank())) {
                    leaks.add(path + "." + field.getKey() + " = " + value);
                }
                scan(value, path + "." + field.getKey(), leaks);
            }
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                scan(node.get(i), path + "[" + i + "]", leaks);
            }
        } else if (node.isTextual()) {
            scanText(node.asText(), path, leaks);
        }
    }

    private static void scanText(String text, String path, List<String> leaks) {
        if (text == null) {
            return;
        }
        if (EMAIL.matcher(text).find()) {
            leaks.add(path + " trông như email: " + text);
        }
        if (VN_PHONE.matcher(text).find()) {
            leaks.add(path + " trông như số điện thoại: " + text);
        }
    }

    private static SecretKey key(String secret) {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    private static String b64(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
}
