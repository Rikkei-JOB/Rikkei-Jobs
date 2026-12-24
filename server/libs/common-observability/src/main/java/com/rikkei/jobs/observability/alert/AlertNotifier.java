package com.rikkei.jobs.observability.alert;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;

/**
 * NT-09: gửi cảnh báo lỗi 5xx về kênh nhóm (Discord webhook và/hoặc Telegram bot).
 *
 * <ul>
 *   <li>Gửi bất đồng bộ, không bao giờ làm chậm hay hỏng request đang lỗi.</li>
 *   <li>Cùng method + đường dẫn + mã lỗi chỉ báo một lần trong {@code dedupeSeconds}; số lần bị gộp được ghi ở tin kế tiếp,
 *       để một sự cố kéo dài không làm ngập kênh.</li>
 *   <li>Không ghi URL webhook hay token vào log.</li>
 * </ul>
 */
@Slf4j
public class AlertNotifier {

    static final int MAX_ERROR_CHARS = 500;
    private static final int MAX_TRACKED_KEYS = 1000;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    private final AlertProperties properties;
    private final String service;
    private final HttpClient http;
    private final Clock clock;
    private final String telegramBaseUrl;
    private final Map<String, Window> recent = new ConcurrentHashMap<>();

    public AlertNotifier(AlertProperties properties, String service) {
        this(properties, service, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build(),
                Clock.systemUTC(), "https://api.telegram.org");
    }

    AlertNotifier(AlertProperties properties, String service, HttpClient http, Clock clock, String telegramBaseUrl) {
        this.properties = properties;
        this.service = service == null || service.isBlank() ? "unknown-service" : service;
        this.http = http;
        this.clock = clock;
        this.telegramBaseUrl = telegramBaseUrl;
    }

    public boolean isActive() {
        return properties.isActive();
    }

    /** Báo một lỗi; trả về true nếu tin được gửi đi (không bị gộp, có kênh nhận). */
    public boolean notify(AlertEvent event) {
        if (!isActive() || event.status() < 500) {
            return false;
        }
        Integer merged = admit(event.method() + " " + event.path() + " " + event.status());
        if (merged == null) {
            return false;
        }
        String text = format(event, merged);
        if (properties.hasDiscord()) {
            send("Discord", properties.getDiscordWebhookUrl(), "{\"content\":" + json(limit(text, 1900)) + "}");
        }
        if (properties.hasTelegram()) {
            String url = telegramBaseUrl + "/bot" + properties.getTelegramBotToken() + "/sendMessage";
            send("Telegram", url, "{\"chat_id\":" + json(properties.getTelegramChatId())
                    + ",\"text\":" + json(limit(text, 4000)) + ",\"disable_web_page_preview\":true}");
        }
        return true;
    }

    /** null nếu lỗi này vừa được báo; ngược lại là số lần trùng đã gộp từ tin trước. */
    private Integer admit(String key) {
        Instant now = clock.instant();
        Duration window = Duration.ofSeconds(Math.max(0, properties.getDedupeSeconds()));
        if (recent.size() > MAX_TRACKED_KEYS) {
            recent.clear();
        }
        int[] merged = {-1};
        recent.compute(key, (k, current) -> {
            if (current == null || !now.isBefore(current.sentAt.plus(window))) {
                merged[0] = current == null ? 0 : current.suppressed;
                return new Window(now, 0);
            }
            return new Window(current.sentAt, current.suppressed + 1);
        });
        return merged[0] < 0 ? null : merged[0];
    }

    String format(AlertEvent event, int merged) {
        ZoneId zone = ZoneId.of(properties.getZone());
        StringBuilder text = new StringBuilder()
                .append("🚨 Lỗi ").append(event.status()).append(" ở ").append(service)
                .append(" (").append(properties.getEnvironment()).append(")\n")
                .append(event.method()).append(' ').append(event.path()).append('\n')
                .append("Thời điểm: ").append(TIME.format(event.at().atZone(zone))).append(" (").append(zone).append(")");
        if (event.error() != null && !event.error().isBlank()) {
            text.append("\nLỗi: ").append(limit(event.error(), MAX_ERROR_CHARS));
        }
        if (event.traceId() != null && !event.traceId().isBlank()) {
            text.append("\nTrace: ").append(event.traceId());
        }
        if (merged > 0) {
            text.append("\n(+").append(merged).append(" lần tương tự đã gộp trong ")
                    .append(properties.getDedupeSeconds()).append(" giây trước)");
        }
        return text.toString();
    }

    private void send(String channel, String url, String body) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            http.sendAsync(request, HttpResponse.BodyHandlers.discarding()).whenComplete((response, error) -> {
                if (error != null) {
                    log.warn("Không gửi được cảnh báo qua {}: {}", channel, error.toString());
                } else if (response.statusCode() >= 300) {
                    log.warn("Kênh {} từ chối cảnh báo: HTTP {}", channel, response.statusCode());
                }
            });
        } catch (RuntimeException e) {
            // URL sai định dạng... Không để lỗi cảnh báo che lỗi gốc.
            log.warn("Không gửi được cảnh báo qua {}: {}", channel, e.toString());
        }
    }

    static String limit(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max - 1) + "…";
    }

    static String json(String value) {
        StringBuilder out = new StringBuilder(value.length() + 2).append('"');
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        return out.append('"').toString();
    }

    private record Window(Instant sentAt, int suppressed) {
    }
}
