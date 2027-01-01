package com.rikkei.jobs.company.dto.request;

import com.rikkei.jobs.company.entity.JobLevel;
import com.rikkei.jobs.company.entity.JobType;
import com.rikkei.jobs.company.entity.WorkMode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import lombok.Data;

/** HR tạo/sửa JD. Cố ý không có id, companyId, status: các trường này do hệ thống quyết định. */
@Data
public class JobRequest {

    @NotBlank(message = "Tiêu đề không được để trống")
    @Size(max = 255, message = "Tiêu đề tối đa 255 ký tự")
    private String title;

    @Size(max = 255, message = "Vị trí tối đa 255 ký tự")
    private String position;

    private JobLevel level;

    private JobType type;
    @Size(max = 100)
    private String preferredBatch;
    @Min(1)
    @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using = StrictDurationWeeks.class)
    private Integer durationWeeks;

    public static class StrictDurationWeeks extends com.fasterxml.jackson.databind.JsonDeserializer<Integer> {
        @Override
        public Integer deserialize(com.fasterxml.jackson.core.JsonParser parser,
                com.fasterxml.jackson.databind.DeserializationContext context) throws java.io.IOException {
            if (!parser.hasToken(com.fasterxml.jackson.core.JsonToken.VALUE_NUMBER_INT))
                return context.reportInputMismatch(Integer.class, "durationWeeks phải là số nguyên");
            return parser.getIntValue();
        }
    }

    @Min(value = 1, message = "Số lượng tuyển tối thiểu là 1")
    private Integer quantity;

    /** Mã tỉnh/thành theo danh mục; null hoặc rỗng = chưa chọn tỉnh nào. Thay toàn bộ tỉnh đã lưu của JD. */
    private List<@NotBlank(message = "Mã tỉnh/thành không được để trống")
            @Size(max = 50, message = "Mã tỉnh/thành tối đa 50 ký tự") String> provinceCodes;

    private WorkMode workMode;

    @PositiveOrZero(message = "Lương tối thiểu không được âm")
    private Long salaryMin;

    @PositiveOrZero(message = "Lương tối đa không được âm")
    private Long salaryMax;

    private String description;

    private String requirements;

    private String benefits;

    /** Ảnh của JD (DN-02): null = giữ nguyên ảnh đang lưu (tạo mới thì rỗng), [] = xoá hết; thứ tự là thứ tự hiển thị. Kiểm ở service bằng CloudinaryImages. */
    private List<String> images;

    private LocalDate deadline;

    /** null = không đổi kỹ năng. */
    @Size(max = 20, message = "Tối đa 20 kỹ năng")
    private List<@Valid JobSkillRequest> skills;
}
