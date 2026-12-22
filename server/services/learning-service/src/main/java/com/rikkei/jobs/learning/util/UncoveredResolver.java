package com.rikkei.jobs.learning.util;

import com.rikkei.jobs.learning.dto.response.GapItemResponse;
import com.rikkei.jobs.learning.dto.response.UncoveredReason;
import com.rikkei.jobs.learning.entity.SkillCourseMapping;
import com.rikkei.jobs.learning.entity.SkillLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tính các kỹ năng còn thiếu nhưng không có bước nào trong lộ trình, kèm lý do.
 * Lớp thuần Java, không phụ thuộc Spring; chỉ dùng dữ liệu DB, không gọi LMS.
 */
public final class UncoveredResolver {

    private UncoveredResolver() {
    }

    /**
     * @param missing           các kỹ năng còn thiếu theo thứ tự đầu vào (không bị sửa)
     * @param pathSkillIds      các kỹ năng đã có bước trong lộ trình
     * @param pathCourseIds     các mã khoá học đã có trong lộ trình
     * @param mappingsBySkill   ánh xạ kỹ năng - khoá học theo skillId
     * @return danh sách kỹ năng chưa có bước, giữ thứ tự đầu vào
     */
    public static List<PathPlanner.UncoveredSkill> resolve(List<GapItemResponse> missing,
                                                           Set<UUID> pathSkillIds,
                                                           Set<String> pathCourseIds,
                                                           Map<UUID, List<SkillCourseMapping>> mappingsBySkill) {
        List<PathPlanner.UncoveredSkill> result = new ArrayList<>();
        for (GapItemResponse item : missing) {
            UUID skillId = item.skill().id();
            if (pathSkillIds.contains(skillId)) {
                continue;
            }
            SkillLevel level = SkillLevel.fromScoreLenient(item.current());
            boolean shared = mappingsBySkill.getOrDefault(skillId, List.of()).stream()
                    .filter(m -> m.getLevelFrom().ordinal() <= level.ordinal()
                            && level.ordinal() <= m.getLevelTo().ordinal())
                    .anyMatch(m -> pathCourseIds.contains(m.getLmsCourseId()));
            result.add(new PathPlanner.UncoveredSkill(skillId,
                    shared ? UncoveredReason.SHARED_COURSE : UncoveredReason.NO_COURSE));
        }
        return result;
    }
}
