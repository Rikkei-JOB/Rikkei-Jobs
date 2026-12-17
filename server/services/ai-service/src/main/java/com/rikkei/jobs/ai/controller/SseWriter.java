package com.rikkei.jobs.ai.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

/**
 * Ghi Server-Sent Events thẳng ra response trên luồng của request. Không dùng SseEmitter vì nó kết thúc bằng async dispatch,
 * lúc đó JwtAuthenticationFilter không chạy lại nên Spring Security coi là chưa đăng nhập.
 * Response chỉ mở khi có event đầu tiên: lỗi xảy ra trước đó vẫn trả đúng mã HTTP và body {code, message}.
 */
@RequiredArgsConstructor
class SseWriter {

    private final HttpServletResponse response;
    private final ObjectMapper json;
    private boolean opened;

    boolean opened() {
        return opened;
    }

    /** false: trình duyệt đã ngắt kết nối. */
    boolean send(String event, Object data) {
        try {
            if (!opened) {
                opened = true;
                response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE + ";charset=UTF-8");
                response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
                // Nginx mặc định gom response, chữ sẽ không hiện dần.
                response.setHeader("X-Accel-Buffering", "no");
            }
            response.getOutputStream().write(("event: " + event + "\ndata: " + json.writeValueAsString(data) + "\n\n")
                    .getBytes(StandardCharsets.UTF_8));
            response.flushBuffer();
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
