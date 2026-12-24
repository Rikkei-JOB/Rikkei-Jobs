package com.rikkei.jobs.common.config.security;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;

/**
 * NT-09: trên server thật ({@code APP_SECURITY_REQUIRE_STRONG_SECRETS=true}) service từ chối khởi động nếu còn dùng
 * khoá mặc định công khai trong repo (application.yml, compose.yaml). Lỗi ghi rõ biến nào cần đặt, không in giá trị.
 */
public class StrongSecretsCheck implements InitializingBean {

    /** Các giá trị mặc định đang nằm công khai trong repo (BUG-05 của NT-08). */
    static final Set<String> PUBLIC_DEFAULTS = Set.of(
            "your_super_secret_jwt_key_at_least_256_bits_long_rikkei_jobs",
            "dev-internal-key",
            "dev-key",
            "postgres",
            "guest");

    private static final int MIN_JWT_BYTES = 32;

    private final Environment environment;

    public StrongSecretsCheck(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void afterPropertiesSet() {
        List<String> problems = new ArrayList<>();
        String jwt = environment.getProperty("app.jwt.secret");
        if (jwt == null || PUBLIC_DEFAULTS.contains(jwt) || jwt.getBytes(StandardCharsets.UTF_8).length < MIN_JWT_BYTES) {
            problems.add("JWT_SECRET (tối thiểu " + MIN_JWT_BYTES + " byte, không dùng giá trị mặc định)");
        }
        check(problems, "INTERNAL_SERVICE_KEY");
        check(problems, "POSTGRES_PASSWORD");
        check(problems, "LMS_SERVICE_KEY");
        if (!problems.isEmpty()) {
            throw new IllegalStateException("APP_SECURITY_REQUIRE_STRONG_SECRETS=true nhưng các biến sau đang thiếu "
                    + "hoặc dùng giá trị mặc định công khai: " + String.join(", ", problems));
        }
    }

    /** Biến không đặt thì bỏ qua (service đó không dùng); đặt mà trùng giá trị mặc định thì báo. */
    private void check(List<String> problems, String name) {
        String value = environment.getProperty(name);
        if (value != null && PUBLIC_DEFAULTS.contains(value)) {
            problems.add(name);
        }
    }
}
