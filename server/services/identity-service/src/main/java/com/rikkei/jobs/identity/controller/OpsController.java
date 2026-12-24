package com.rikkei.jobs.identity.controller;

import com.rikkei.jobs.common.config.security.principle.Roles;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** NT-09: công cụ vận hành cho quản trị, qua gateway: /api/v1/admin/ops/**. Chỉ ADMIN. */
@Tag(name = "Quản trị - Vận hành")
@RestController
@RequestMapping("/admin/ops")
@PreAuthorize(Roles.ADMIN)
public class OpsController {

    /** Dùng khi nghiệm thu: lỗi văng ra như một lỗi thật, đi qua bộ xử lý lỗi chung và bộ lọc cảnh báo. */
    static final String TEST_ERROR = "Lỗi thử để kiểm tra cảnh báo 5xx (NT-09), không phải sự cố thật";

    @Operation(summary = "Gây lỗi 500 thử để kiểm tra cảnh báo",
            description = "Vai trò: ADMIN. Luôn trả 500 INTERNAL_ERROR. Nếu đã đặt ALERT_DISCORD_WEBHOOK_URL hoặc "
                    + "ALERT_TELEGRAM_BOT_TOKEN + ALERT_TELEGRAM_CHAT_ID thì nhóm nhận tin trong vài giây, kèm đường dẫn và thời điểm. "
                    + "Gọi lại trong 60 giây chỉ gộp vào tin kế tiếp, không gửi thêm.")
    @ApiResponse(responseCode = "500", description = "INTERNAL_ERROR: lỗi thử")
    @PostMapping("/alert-test")
    public void alertTest() {
        throw new IllegalStateException(TEST_ERROR);
    }
}
