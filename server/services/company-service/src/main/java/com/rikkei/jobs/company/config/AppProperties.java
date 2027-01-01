package com.rikkei.jobs.company.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** JWT (app.jwt.*) do JwtProperties của common-core đọc. */
@Getter
@Setter
@ConfigurationProperties(prefix = "app")
public class AppProperties {
    private Identity identity = new Identity();
    private Profile profile = new Profile();
    private Recruitment recruitment = new Recruitment();
    private Internal internal = new Internal();
    private Upload upload = new Upload();
    private Cloudinary cloudinary = new Cloudinary();
    private DevData devData = new DevData();
    private Search search = new Search();
    private Invite invite = new Invite();
    private JobBoard jobBoard = new JobBoard();

    @Getter
    @Setter
    public static class JobBoard {
        /**
         * DN-04: trần số JD mới nhất khớp bộ lọc được tính điểm và xếp khi {@code sort=match};
         * vượt trần thì JD cũ hơn không được xếp.
         */
        private int matchSortLimit = 1000;
    }

    @Getter
    @Setter
    public static class Search {
        /**
         * DN-03: trần số ứng viên tính điểm cho mỗi lần tìm. Phải tính cả tập rồi mới sắp theo điểm khớp được,
         * nên đây là chỗ NT-16 sẽ tối ưu sau. Vượt trần thì vẫn trả 200 kèm cờ truncated.
         */
        private int candidateLimit = 500;

        /**
         * NT-16: hỏi profile-service "ai thay đổi" tối đa một lần trong khoảng này; các lần tìm liền nhau dùng bản sao
         * đã có. Đổi kỹ năng JD không phụ thuộc khoảng này (đánh dấu stale ngay trong company-service).
         */
        private java.time.Duration syncInterval = java.time.Duration.ofSeconds(2);

        /** NT-16: đọc lùi lại một đoạn trước mốc đã đồng bộ, để không sót thay đổi của transaction commit muộn. */
        private java.time.Duration syncOverlap = java.time.Duration.ofSeconds(5);

        /** NT-16: đã có bản sao thì đồng bộ chạy nền, lần tìm không chờ profile-service. Test tắt để kiểm tra ngay. */
        private boolean syncAsync = true;

        /** NT-16: tác vụ nền tính sẵn điểm khớp cho JD đang tuyển (JD mới duyệt, đổi kỹ năng, ứng viên đổi điểm). */
        private boolean warmEnabled = true;
    }

    @Getter
    @Setter
    public static class Invite {
        /** Dưới ngưỡng này company-service chặn ngay, không gọi sang recruitment. */
        private int minMatchScore = 50;
        private int messageMin = 50;
        private int messageMax = 500;
    }

    @Getter
    @Setter
    public static class Identity {
        private String baseUrl = "http://localhost:8081";
    }

    @Getter
    @Setter
    public static class Profile {
        private String baseUrl = "http://localhost:8082";
    }

    @Getter
    @Setter
    public static class Recruitment {
        private String baseUrl = "http://localhost:8083";
    }

    @Getter
    @Setter
    public static class Internal {
        /** Khoá X-Internal-Key khi gọi /internal/** của identity, profile và recruitment-service. */
        private String serviceKey = "";
    }

    @Getter
    @Setter
    public static class Upload {
        private String dir = "./data/uploads";
    }

    /**
     * DN-01/DN-02: cấu hình ký upload ảnh giới thiệu lên Cloudinary.
     * Không gắn {@code @ToString}/{@code @Data} để {@code apiSecret} không bao giờ lọt vào log.
     */
    @Getter
    @Setter
    public static class Cloudinary {
        private String cloudName = "";
        private String apiKey = "";
        private String apiSecret = "";
        private String uploadFolder = "rikkei-jobs/intro";

        // Cắt khoảng trắng một lần ở đây để giá trị trả cho client và giá trị validator dùng luôn là một.
        public void setCloudName(String cloudName) {
            this.cloudName = trimToEmpty(cloudName);
        }

        public void setApiKey(String apiKey) {
            this.apiKey = trimToEmpty(apiKey);
        }

        public void setApiSecret(String apiSecret) {
            this.apiSecret = trimToEmpty(apiSecret);
        }

        /** Thư mục rỗng thì giữ thư mục mặc định. */
        public void setUploadFolder(String uploadFolder) {
            String trimmed = trimToEmpty(uploadFolder);
            if (!trimmed.isEmpty()) {
                this.uploadFolder = trimmed;
            }
        }

        private static String trimToEmpty(String value) {
            return value == null ? "" : value.trim();
        }

        public boolean isConfigured() {
            return notBlank(cloudName) && notBlank(apiKey) && notBlank(apiSecret);
        }

        private static boolean notBlank(String value) {
            return value != null && !value.isBlank();
        }
    }

    @Getter
    @Setter
    public static class DevData {
        private boolean enabled = false;
    }
}
