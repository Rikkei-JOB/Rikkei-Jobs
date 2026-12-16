package com.rikkei.jobs.recruitment.client;

import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Component
public class RecruitmentReportSources {
    private final RestClient company;
    private final RestClient profile;

    public RecruitmentReportSources(RestClient.Builder builder,
        @Value("${app.recruitment.company-base-url}") String companyUrl,
        @Value("${app.recruitment.company-service-key}") String companyKey,
        @Value("${app.recruitment.profile-base-url}") String profileUrl,
        @Value("${app.recruitment.profile-service-key}") String profileKey) {
        company = RecruitmentHttpSupport.client(builder, companyUrl).mutate()
            .defaultHeader("X-Internal-Key", companyKey).build();
        profile = RecruitmentHttpSupport.client(builder, profileUrl).mutate()
            .defaultHeader("X-Internal-Key", profileKey).build();
    }

    public record ViewFilter(Instant startInclusive, Instant endExclusive, UUID companyId, UUID jobId,
                             List<UUID> candidateIds) {}
    public record ViewRow(LocalDate day, UUID companyId, String companyName, UUID jobId, String jobTitle, long views) {}
    public record JobName(UUID companyId, String companyName, UUID jobId, String jobTitle) {}
    public record CourseMembers(List<UUID> userIds) {}

    public List<UUID> candidates(String courseName) {
        try {
            var response = profile.get().uri("/internal/profiles/recruitment-course?courseName={course}", courseName)
                .retrieve().body(CourseMembers.class);
            if (response == null || response.userIds() == null) throw unavailable();
            return response.userIds();
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    public List<ViewRow> views(ViewFilter scope) {
        try {
            var response = company.post().uri("/internal/jobs/recruitment-views").body(scope)
                .retrieve().body(ViewRow[].class);
            if (response == null) throw unavailable();
            return Arrays.asList(response);
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    public List<JobName> names(List<UUID> jobIds) {
        if (jobIds.isEmpty()) return List.of();
        try {
            var response = company.post().uri("/internal/jobs/recruitment-job-names").body(jobIds)
                .retrieve().body(JobName[].class);
            if (response == null) throw unavailable();
            return Arrays.asList(response);
        } catch (RestClientException ex) {
            throw unavailable();
        }
    }

    private RecruitmentDependencyException unavailable() {
        return new RecruitmentDependencyException(503, "REPORT_SOURCE_UNAVAILABLE",
            "Chưa thể tải dữ liệu báo cáo tuyển dụng. Vui lòng thử lại.");
    }
}
