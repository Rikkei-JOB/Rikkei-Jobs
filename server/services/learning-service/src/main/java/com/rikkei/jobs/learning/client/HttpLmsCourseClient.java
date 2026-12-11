package com.rikkei.jobs.learning.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.learning.config.AppProperties;
import com.rikkei.jobs.learning.exception.LearningErrorCode;
import com.rikkei.jobs.learning.exception.LearningException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Client HTTP gọi hệ thống LMS cho danh sách khoá học và ghi danh.
 * Không thử lại; không bao giờ ghi giá trị khoá dịch vụ ra log.
 */
@Slf4j
@Component
public class HttpLmsCourseClient implements LmsCourseClient {

    private static final String SERVICE_KEY_HEADER = "X-Service-Key";
    private static final String NOT_FOUND_MESSAGE = "Không tìm thấy khoá học hoặc tài khoản LMS";
    private static final String UNAVAILABLE_MESSAGE =
            "Không kết nối được hệ thống LMS, vui lòng thử lại.";
    private static final Set<String> VALID_STATUSES =
            Set.of("ENROLLED", "IN_PROGRESS", "COMPLETED");

    private final RestClient restClient;
    private final String baseUrl;
    private final String serviceKey;

    @Autowired
    public HttpLmsCourseClient(AppProperties properties) {
        this(properties, Duration.ofSeconds(5));
    }

    public HttpLmsCourseClient(AppProperties properties, Duration timeout) {
        AppProperties.Lms lms = (properties == null || properties.getLms() == null)
                ? new AppProperties.Lms()
                : properties.getLms();
        this.baseUrl = lms.getBaseUrl();
        this.serviceKey = lms.getServiceKey();
        String clientBaseUrl = (this.baseUrl != null && this.baseUrl.isBlank()) ? "" : this.baseUrl;
        this.restClient = ClientSupport.restClient(clientBaseUrl, timeout);
    }

    @Override
    public List<LmsCourse> courses() {
        ensureConfigured();
        try {
            JsonNode body = restClient.get()
                    .uri("/lms/courses")
                    .header(SERVICE_KEY_HEADER, serviceKey)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.isArray()) {
                log.error("LMS trả danh sách khoá học rỗng hoặc không phải mảng JSON");
                throw unavailable();
            }
            List<LmsCourse> courses = new ArrayList<>(body.size());
            for (JsonNode item : body) {
                courses.add(parseCourse(item));
            }
            return List.copyOf(courses);
        } catch (ResourceNotFoundException | LearningException e) {
            throw e;
        } catch (RestClientResponseException e) {
            log.error("LMS trả mã lỗi HTTP {} khi lấy danh sách khoá học", e.getStatusCode().value());
            throw unavailable();
        } catch (Exception e) {
            log.error("Không lấy được danh sách khoá học từ LMS ({})", e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    @Override
    public LmsEnrollment enroll(String lmsUserId, String courseId) {
        ensureConfigured();
        if (lmsUserId == null || lmsUserId.isBlank() || courseId == null || courseId.isBlank()) {
            log.error("Thiếu lmsUserId hoặc courseId khi ghi danh khoá học trên LMS");
            throw unavailable();
        }
        try {
            ResponseEntity<JsonNode> response = restClient.post()
                    .uri("/lms/enrollments")
                    .header(SERVICE_KEY_HEADER, serviceKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new EnrollRequest(lmsUserId, courseId))
                    .retrieve()
                    .toEntity(JsonNode.class);
            if (response.getStatusCode().value() != 201) {
                log.error("LMS trả mã HTTP {} thay vì 201 khi ghi danh khoá học", response.getStatusCode().value());
                throw unavailable();
            }
            LmsEnrollment enrollment = parseEnrollment(response.getBody());
            if (!lmsUserId.equals(enrollment.lmsUserId()) || !courseId.equals(enrollment.courseId())) {
                log.error("Phản hồi ghi danh từ LMS không khớp lmsUserId hoặc courseId đã gửi");
                throw unavailable();
            }
            return enrollment;
        } catch (ResourceNotFoundException | LearningException e) {
            throw e;
        } catch (HttpClientErrorException.Conflict e) {
            throw new LearningException(LearningErrorCode.ALREADY_ENROLLED);
        } catch (HttpClientErrorException.NotFound e) {
            throw new ResourceNotFoundException(NOT_FOUND_MESSAGE);
        } catch (RestClientResponseException e) {
            int status = e.getStatusCode().value();
            if (status == 409) {
                throw new LearningException(LearningErrorCode.ALREADY_ENROLLED);
            }
            if (status == 404) {
                throw new ResourceNotFoundException(NOT_FOUND_MESSAGE);
            }
            log.error("LMS trả mã lỗi HTTP {} khi ghi danh khoá học", status);
            throw unavailable();
        } catch (Exception e) {
            log.error("Không ghi danh được khoá học trên LMS ({})", e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    @Override
    public List<LmsEnrollment> enrollments(String lmsUserId) {
        ensureConfigured();
        if (lmsUserId == null || lmsUserId.isBlank()) {
            log.error("Thiếu lmsUserId khi lấy danh sách ghi danh từ LMS");
            throw unavailable();
        }
        try {
            JsonNode body = restClient.get()
                    .uri("/lms/enrollments/{lmsUserId}", lmsUserId)
                    .header(SERVICE_KEY_HEADER, serviceKey)
                    .retrieve()
                    .body(JsonNode.class);
            if (body == null || !body.isArray()) {
                log.error("LMS trả danh sách ghi danh rỗng hoặc không phải mảng JSON");
                throw unavailable();
            }
            List<LmsEnrollment> enrollments = new ArrayList<>(body.size());
            for (JsonNode item : body) {
                LmsEnrollment enrollment = parseEnrollment(item);
                if (!lmsUserId.equals(enrollment.lmsUserId())) {
                    log.error("Phản hồi danh sách ghi danh từ LMS có phần tử khác lmsUserId yêu cầu");
                    throw unavailable();
                }
                enrollments.add(enrollment);
            }
            return List.copyOf(enrollments);
        } catch (ResourceNotFoundException | LearningException e) {
            throw e;
        } catch (RestClientResponseException e) {
            log.error("LMS trả mã lỗi HTTP {} khi lấy danh sách ghi danh", e.getStatusCode().value());
            throw unavailable();
        } catch (Exception e) {
            log.error("Không lấy được danh sách ghi danh từ LMS ({})", e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private void ensureConfigured() {
        if (baseUrl == null || baseUrl.isBlank()) {
            log.error("Thiếu app.lms.base-url, không gọi được LMS");
            throw unavailable();
        }
        if (serviceKey == null || serviceKey.isBlank()) {
            log.error("Thiếu app.lms.service-key, không gọi được LMS");
            throw unavailable();
        }
    }

    private static LmsCourse parseCourse(JsonNode item) {
        if (item == null || !item.isObject()) {
            log.error("Phần tử khoá học từ LMS không phải object JSON");
            throw unavailable();
        }
        String courseId = parseNonBlankText(item.get("courseId"), "courseId");
        String name = parseNonBlankText(item.get("name"), "name");

        JsonNode skillsNode = item.get("skills");
        if (skillsNode == null || !skillsNode.isArray()) {
            log.error("Phần tử khoá học từ LMS thiếu mảng skills");
            throw unavailable();
        }
        List<String> skills = new ArrayList<>(skillsNode.size());
        for (JsonNode skillNode : skillsNode) {
            if (skillNode == null || !skillNode.isTextual()) {
                log.error("Phần tử trong mảng skills của khoá học LMS không phải chuỗi");
                throw unavailable();
            }
            skills.add(skillNode.textValue());
        }

        JsonNode levelNode = item.get("level");
        String level;
        if (levelNode == null || levelNode.isNull()) {
            level = "";
        } else if (levelNode.isTextual()) {
            level = levelNode.textValue();
        } else {
            log.error("Trường level của khoá học LMS không phải chuỗi");
            throw unavailable();
        }

        return new LmsCourse(courseId, name, List.copyOf(skills), level);
    }

    private static LmsEnrollment parseEnrollment(JsonNode node) {
        if (node == null || !node.isObject()) {
            log.error("Bản ghi ghi danh từ LMS rỗng hoặc không phải object JSON");
            throw unavailable();
        }
        String lmsUserId = parseNonBlankText(node.get("lmsUserId"), "lmsUserId");
        String courseId = parseNonBlankText(node.get("courseId"), "courseId");

        JsonNode progressNode = node.get("progress");
        if (progressNode == null || !progressNode.isIntegralNumber() || !progressNode.canConvertToInt()) {
            log.error("Trường progress từ LMS thiếu hoặc không phải số nguyên int");
            throw unavailable();
        }
        int progress = progressNode.intValue();

        JsonNode scoreNode = node.get("score");
        BigDecimal score;
        if (scoreNode == null || scoreNode.isNull()) {
            score = null;
        } else if (scoreNode.isNumber()) {
            score = scoreNode.decimalValue();
        } else {
            log.error("Trường score từ LMS không phải số hoặc null");
            throw unavailable();
        }

        JsonNode statusNode = node.get("status");
        if (statusNode == null || !statusNode.isTextual() || !VALID_STATUSES.contains(statusNode.textValue())) {
            log.error("Trường status từ LMS thiếu hoặc không thuộc tập trạng thái hợp lệ");
            throw unavailable();
        }
        String status = statusNode.textValue();

        Instant enrolledAt = parseInstant(node.get("enrolledAt"), "enrolledAt");
        return new LmsEnrollment(lmsUserId, courseId, progress, score, status, enrolledAt);
    }

    private static String parseNonBlankText(JsonNode node, String fieldName) {
        if (node == null || !node.isTextual() || node.textValue().isBlank()) {
            log.error("Trường {} từ LMS thiếu, rỗng hoặc không phải chuỗi", fieldName);
            throw unavailable();
        }
        return node.textValue();
    }

    private static Instant parseInstant(JsonNode node, String fieldName) {
        if (node == null || !node.isTextual()) {
            log.error("Trường {} từ LMS thiếu hoặc không phải chuỗi", fieldName);
            throw unavailable();
        }
        String text = node.textValue();
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException first) {
            try {
                return OffsetDateTime.parse(text).toInstant();
            } catch (DateTimeParseException second) {
                log.error("Trường {} từ LMS không đúng định dạng ISO 8601", fieldName);
                throw unavailable();
            }
        }
    }

    private static LearningException unavailable() {
        return new LearningException(LearningErrorCode.EXTERNAL_UNAVAILABLE, UNAVAILABLE_MESSAGE);
    }

    private record EnrollRequest(String lmsUserId, String courseId) {
    }
}
