package com.rikkei.jobs.observability.alert;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * NT-09: cấu hình cảnh báo lỗi 5xx. Đọc từ biến môi trường (relaxed binding), ví dụ
 * {@code ALERT_DISCORD_WEBHOOK_URL}, {@code ALERT_TELEGRAM_BOT_TOKEN}, {@code ALERT_TELEGRAM_CHAT_ID}.
 * Không đặt kênh nào thì không gửi gì, nên chạy local hay chạy test không cần cấu hình.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "alert")
public class AlertProperties {

    /** Tắt hẳn cảnh báo (ALERT_ENABLED=false). */
    private boolean enabled = true;

    /** Webhook kênh Discord: Server Settings → Integrations → Webhooks. */
    private String discordWebhookUrl;

    /** Token bot Telegram (BotFather) và id nhóm nhận tin. Cần đủ cả hai. */
    private String telegramBotToken;
    private String telegramChatId;

    /** Cùng một lỗi (method, đường dẫn, mã) chỉ báo một lần trong khoảng này; các lần sau được gộp vào tin kế tiếp. */
    private int dedupeSeconds = 60;

    /** Tên môi trường hiện trong tin, ví dụ "production". */
    private String environment = "local";

    /** Múi giờ hiển thị thời điểm lỗi. */
    private String zone = "Asia/Ho_Chi_Minh";

    public boolean hasDiscord() {
        return notBlank(discordWebhookUrl);
    }

    public boolean hasTelegram() {
        return notBlank(telegramBotToken) && notBlank(telegramChatId);
    }

    public boolean isActive() {
        return enabled && (hasDiscord() || hasTelegram());
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
