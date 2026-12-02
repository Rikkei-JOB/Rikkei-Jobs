package com.rikkei.jobs.learning.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Cấu hình địa chỉ các service liên quan và khoá gọi API nội bộ (JWT do common-core đọc). */
@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Profile profile = new Profile();
    private Company company = new Company();
    private Internal internal = new Internal();

    @Getter
    @Setter
    public static class Profile {
        /** Địa chỉ gốc của profile-service. */
        private String baseUrl = "";
    }

    @Getter
    @Setter
    public static class Company {
        /** Địa chỉ gốc của company-service. */
        private String baseUrl = "";
    }

    @Getter
    @Setter
    public static class Internal {
        /** Khoá X-Internal-Key khi gọi /internal/** của profile-service và company-service. */
        private String serviceKey = "";
    }
}
