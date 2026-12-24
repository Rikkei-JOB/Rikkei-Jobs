package com.rikkei.jobs.ai.dto.request;

import com.rikkei.jobs.ai.config.AiProvider;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** PUT /admin/ai-config. model trống thì dùng model mặc định của provider. */
public record AiConfigRequest(
        @NotNull(message = "Chọn provider") AiProvider provider,
        @Size(max = 100, message = "Tên model tối đa 100 ký tự") String model,
        @NotNull(message = "Nhập nhiệt độ")
        @DecimalMin(value = "0", message = "Nhiệt độ từ 0 đến 2")
        @DecimalMax(value = "2", message = "Nhiệt độ từ 0 đến 2")
        @Digits(integer = 1, fraction = 2, message = "Nhiệt độ tối đa 2 chữ số thập phân") BigDecimal temperature,
        @NotNull(message = "Nhập số token tối đa")
        @Min(value = 1, message = "Số token từ 1 đến 8192")
        @Max(value = 8192, message = "Số token từ 1 đến 8192") Integer maxTokens,
        @NotNull(message = "Nhập hạn mức")
        @Min(value = 1, message = "Hạn mức từ 1 đến 10000 lượt/ngày")
        @Max(value = 10000, message = "Hạn mức từ 1 đến 10000 lượt/ngày") Integer dailyLimitPerUser,
        @NotNull(message = "Chọn bật hoặc tắt") Boolean enabled) {
}
