package com.rikkei.jobs.recruitment.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * DN-03: các ngưỡng bảo vệ ứng viên khỏi bị làm phiền. Đều chỉnh được qua cấu hình, không chôn trong code.
 *
 * <p>Nguyên tắc: hồ sơ công khai là lời mời xem, không phải lời mời được làm phiền. Quyền gửi lời mời là
 * thứ HR phải đổi bằng độ phù hợp thật, sự chú tâm và một hạn mức có hạn.
 */
@Component
@ConfigurationProperties(prefix = "app.invite")
@Getter
@Setter
public class InviteProperties {

    /** Dưới ngưỡng này thì không mời được: "xứng đáng" đo bằng điểm khớp của DN-06. */
    private int minMatchScore = 50;

    /** Hạn mức lời mời đang chờ của một JD. Khan hiếm ép HR chọn kỹ. */
    private int perJobQuota = 30;

    /** Trần hộp lời mời của ứng viên: bảo vệ kể cả khi họ không biết có cái nút nào. */
    private int maxPendingPerCandidate = 5;

    /** Cùng công ty + cùng ứng viên: bấy nhiêu ngày mới được mời cho một JD khác. */
    private int companyCooldownDays = 30;

    /** Lời nhắn phải do người viết, đếm theo ký tự chứ không phải byte. */
    private int messageMin = 50;

    private int messageMax = 500;

    /** Tạm nghỉ không được dài hơn ngần này, để nó không thành nút tắt hẳn trá hình. */
    private int maxPauseDays = 90;
}
