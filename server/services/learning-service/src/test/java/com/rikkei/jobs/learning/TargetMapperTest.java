package com.rikkei.jobs.learning;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.learning.dto.response.TargetPositionResponse;
import com.rikkei.jobs.learning.dto.response.TargetResponse;
import com.rikkei.jobs.learning.entity.TargetPosition;
import com.rikkei.jobs.learning.entity.TargetType;
import com.rikkei.jobs.learning.mapper.TargetMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TargetMapperTest {

    private final TargetMapper mapper = new TargetMapper();

    @Test
    void toResponseMapsAllFieldsAndSkillCount() {
        UUID id = UUID.fromString("00000000-0000-0000-0004-000000000001");
        TargetPosition position = new TargetPosition(
                id,
                "JAVA_BACKEND_FRESHER",
                "Java Backend Fresher",
                "Lộ trình phát triển backend Java");

        TargetPositionResponse response = mapper.toResponse(position, 8);

        assertThat(response).isEqualTo(new TargetPositionResponse(
                id,
                "JAVA_BACKEND_FRESHER",
                "Java Backend Fresher",
                "Lộ trình phát triển backend Java",
                8));
    }

    @Test
    void toResponsePreservesNullDescription() {
        UUID id = UUID.fromString("00000000-0000-0000-0004-000000000002");
        TargetPosition position = new TargetPosition(id, "TESTER", "Tester", null);

        TargetPositionResponse response = mapper.toResponse(position, 7);

        assertThat(response.id()).isEqualTo(id);
        assertThat(response.code()).isEqualTo("TESTER");
        assertThat(response.name()).isEqualTo("Tester");
        assertThat(response.description()).isNull();
        assertThat(response.skillCount()).isEqualTo(7);
    }

    @Test
    void toTargetMapsPositionWithPositionType() {
        UUID id = UUID.fromString("00000000-0000-0000-0004-000000000001");
        TargetPosition position = new TargetPosition(
                id,
                "JAVA_BACKEND_FRESHER",
                "Java Backend Fresher",
                "Mô tả");

        TargetResponse response = mapper.toTarget(position);

        assertThat(response).isEqualTo(new TargetResponse(TargetType.POSITION, id, "Java Backend Fresher"));
    }

    @Test
    void toJobTargetMapsJobWithTitle() {
        UUID jobId = UUID.randomUUID();

        TargetResponse response = mapper.toJobTarget(jobId, "Lập trình viên Java Junior");

        assertThat(response).isEqualTo(new TargetResponse(TargetType.JOB, jobId, "Lập trình viên Java Junior"));
    }

    @Test
    void toJobTargetPreservesNullTitle() {
        UUID jobId = UUID.randomUUID();

        TargetResponse response = mapper.toJobTarget(jobId, null);

        assertThat(response).isEqualTo(new TargetResponse(TargetType.JOB, jobId, null));
    }
}
