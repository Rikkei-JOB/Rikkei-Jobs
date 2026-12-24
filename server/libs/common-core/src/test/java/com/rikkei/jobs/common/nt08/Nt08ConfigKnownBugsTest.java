package com.rikkei.jobs.common.nt08;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * NT-08: tái hiện lỗi cấu hình đã ghi trong docs/bugs.md (tag {@code nt08-bug}, không chạy trong CI).
 * Đọc thẳng application.yml của mọi service (chạy từ thư mục libs/common-core như Maven vẫn làm).
 */
@Tag("nt08-bug")
class Nt08ConfigKnownBugsTest {

    /** Khoá có giá trị dự phòng công khai: {@code ${JWT_SECRET:...}}, {@code ${...:dev-internal-key}}. */
    static final Pattern PUBLIC_FALLBACK =
        Pattern.compile("\\$\\{(JWT_SECRET|[A-Z_]*SERVICE_KEY):(?!\\$\\{)([^}]+)}");

    /**
     * BUG-05: thiếu biến môi trường JWT_SECRET / INTERNAL_SERVICE_KEY thì service vẫn chạy bằng giá trị mặc định nằm
     * trong repo, ai đọc mã nguồn cũng ký được token ADMIN hoặc gọi được /internal/**. Mong đợi: không có giá trị dự
     * phòng (hoặc chỉ ở profile dev) và service không khởi động khi thiếu.
     */
    @Test
    void bug05NoPublicFallbackForSecrets() throws IOException {
        Path services = Path.of("..", "..", "services").toAbsolutePath().normalize();
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(services, 5)) {
            for (Path yml : files.filter(p -> p.getFileName().toString().equals("application.yml"))
                .filter(p -> p.toString().replace('\\', '/').contains("/src/main/resources/")).toList()) {
                Matcher m = PUBLIC_FALLBACK.matcher(Files.readString(yml));
                while (m.find()) {
                    found.add(services.relativize(yml).toString().split("[/\\\\]")[0] + ": " + m.group(1));
                }
            }
        }
        assertThat(found).as("khoá bí mật có giá trị mặc định công khai").isEmpty();
    }
}
