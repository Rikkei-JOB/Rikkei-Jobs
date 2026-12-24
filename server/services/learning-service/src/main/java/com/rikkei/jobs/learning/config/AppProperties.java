package com.rikkei.jobs.learning.config;

import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Cấu hình địa chỉ các service liên quan, khoá gọi API nội bộ/LMS và tuỳ chọn học tập (JWT do common-core đọc). */
@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private Profile profile = new Profile();
    private Company company = new Company();
    private Internal internal = new Internal();
    private Lms lms = new Lms();
    private Identity identity = new Identity();
    private Learning learning = new Learning();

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

    @Getter
    @Setter
    public static class Lms {
        /** Địa chỉ gốc của hệ thống LMS (mock). */
        private String baseUrl = "";

        /** Khoá X-Service-Key khi gọi API của mock LMS. */
        private String serviceKey = "";
    }

    @Getter
    @Setter
    public static class Identity {
        /** Địa chỉ gốc của identity-service. */
        private String baseUrl = "";
    }

    @Getter
    @Setter
    public static class Learning {
        /** Trọng số bằng chứng kỹ năng khi hoàn thành khoá học LMS. */
        private BigDecimal courseEvidenceWeight = BigDecimal.ONE;

        /** Bật/tắt job đồng bộ tiến độ ghi danh hằng ngày. */
        private boolean refreshEnabled = false;

        /** Biểu thức cron chạy job đồng bộ tiến độ ghi danh hằng ngày. */
        private String refreshCron = "0 0 2 * * *";
    }
}
