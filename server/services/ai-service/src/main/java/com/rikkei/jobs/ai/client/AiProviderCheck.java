package com.rikkei.jobs.ai.client;

import com.rikkei.jobs.ai.config.AiProperties;
import com.rikkei.jobs.ai.exception.AiBlockedException;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Hỏi thử nhà cung cấp một câu ngắn trước khi lưu cấu hình, cùng dạng yêu cầu như lời gọi thật.
 * Không tính lượt của tài khoản, không ghi ai_logs; nhà cung cấp vẫn tính vài token.
 */
@Slf4j
@Component
public class AiProviderCheck {

    enum Outcome { OK, BAD_KEY, BAD_MODEL, REJECTED, QUOTA, UNREACHABLE }

    private static final String PROMPT = "Trả lời đúng một từ: OK";

    private final HttpAiClient http;

    public AiProviderCheck(AiProperties props) {
        this.http = new HttpAiClient(Duration.ofSeconds(props.getTimeoutSeconds()));
    }

    /** Địa chỉ, key và model phải dùng được, nếu không thì ném lỗi kèm lý do cho quản trị. */
    public void requireUsable(AiOptions options) {
        switch (ask(options)) {
            case OK -> { }
            case BAD_KEY -> throw new BadRequestException(
                    "API key sai, đã bị thu hồi hoặc không có quyền gọi mô hình. Chưa lưu.");
            case BAD_MODEL -> throw new BadRequestException("Không có mô hình \"" + options.model()
                    + "\" ở nhà cung cấp này, địa chỉ API sai, hoặc API key không được dùng mô hình đó. Chưa lưu.");
            case REJECTED -> throw new BadRequestException("Nhà cung cấp không trả lời được bằng mô hình \"" + options.model()
                    + "\": tên mô hình hay địa chỉ API sai, mô hình không trả lời văn bản, hoặc tài khoản hết tiền. Chưa lưu.");
            case QUOTA -> throw new BadRequestException(
                    "Tài khoản nhà cung cấp đã hết hạn mức cho mô hình \"" + options.model() + "\". Chưa lưu.");
            case UNREACHABLE -> throw new AiBlockedException(HttpStatus.SERVICE_UNAVAILABLE, "AI_UNAVAILABLE",
                    "Chưa kiểm tra được với nhà cung cấp (sai địa chỉ, mất kết nối, quá thời gian hoặc họ đang lỗi). Chưa lưu.");
        }
    }

    private Outcome ask(AiOptions options) {
        try {
            http.complete(PROMPT, options);
            return Outcome.OK;
        } catch (RuntimeException e) {
            Outcome outcome = outcomeOf(e);
            log.info("Kiểm tra {} / {}: {}", options.baseUrl(), options.model(), outcome);
            return outcome;
        }
    }

    static Outcome outcomeOf(RuntimeException e) {
        if (e instanceof RestClientResponseException http) {
            int status = http.getStatusCode().value();
            String body = http.getResponseBodyAsString();
            // OpenAI báo 403 model_not_found khi project không được dùng model; Gemini báo key sai bằng 400.
            if (status == 404 || body.contains("model_not_found")) {
                return Outcome.BAD_MODEL;
            }
            if (status == 401 || status == 403 || body.contains("API_KEY_INVALID")) {
                return Outcome.BAD_KEY;
            }
            if (status == 429) {
                return Outcome.QUOTA;
            }
            return http.getStatusCode().is4xxClientError() ? Outcome.REJECTED : Outcome.UNREACHABLE;
        }
        // Lỗi còn lại của HttpAiClient là "trả về rỗng": địa chỉ không phải API chat hoặc mô hình không trả văn bản.
        return e instanceof RestClientException ? Outcome.UNREACHABLE : Outcome.REJECTED;
    }
}
