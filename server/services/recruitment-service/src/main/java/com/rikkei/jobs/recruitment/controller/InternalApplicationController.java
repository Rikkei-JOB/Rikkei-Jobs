package com.rikkei.jobs.recruitment.controller;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.recruitment.entity.ApplicationStatus;
import com.rikkei.jobs.recruitment.entity.InvitationStatus;
import com.rikkei.jobs.recruitment.repository.ApplicationRepository;
import com.rikkei.jobs.recruitment.repository.JobInvitationRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Internal check used by company-service: has this candidate applied to this job (any status)? */
@RestController
@RequestMapping("/internal/applications")
public class InternalApplicationController {
    public record Exists(boolean applied) {}

    /** DN-03: đủ 6 khoá trạng thái (không đếm WITHDRAWN) cộng hai số về lời mời, cho bảng JD của HR. */
    public record JobStats(UUID jobId, Map<ApplicationStatus, Long> counts,
                           long invitedCount, long appliedFromInviteCount, long totalApplications) {}

    public record JobStatsList(List<JobStats> items) {}

    /** HR quan tâm người đang trong quy trình, nên đơn đã rút không nằm trong bất kỳ khoá nào. */
    private static final List<ApplicationStatus> COUNTED = List.of(
        ApplicationStatus.SUBMITTED, ApplicationStatus.SCREENING, ApplicationStatus.INTERVIEW,
        ApplicationStatus.OFFER, ApplicationStatus.HIRED, ApplicationStatus.REJECTED);

    private final ApplicationRepository applications;
    private final JobInvitationRepository invitations;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final String key;

    public InternalApplicationController(ApplicationRepository applications,
        JobInvitationRepository invitations, org.springframework.jdbc.core.JdbcTemplate jdbc,
        @Value("${app.recruitment.internal-service-key:}") String key) {
        this.applications = applications;
        this.invitations = invitations;
        this.jdbc = jdbc;
        this.key = key;
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAnyRole('HR','STAFF')")
    public JobStatsList stats(@RequestParam(name = "jobIds", required = false) List<UUID> jobIds,
        @RequestHeader(value = "X-Internal-Key", required = false) String provided) {
        verify(provided);
        List<UUID> ids = jobIds == null ? List.of() : jobIds.stream().distinct().toList();
        if (ids.isEmpty()) {
            return new JobStatsList(List.of());
        }

        Map<UUID, Map<ApplicationStatus, Long>> counted = new LinkedHashMap<>();
        for (UUID id : ids) {
            Map<ApplicationStatus, Long> zeros = new EnumMap<>(ApplicationStatus.class);
            COUNTED.forEach(s -> zeros.put(s, 0L));
            counted.put(id, zeros);
        }
        Map<UUID, Long> totals = new LinkedHashMap<>();
        String placeholders = ids.stream().map(i -> "?").collect(java.util.stream.Collectors.joining(","));
        jdbc.query("select job_id, status, count(*) as total from recruitment.applications"
            + " where job_id in (" + placeholders + ")"
            + " group by job_id, status", rs -> {
                UUID jobId = rs.getObject("job_id", UUID.class);
                ApplicationStatus status = ApplicationStatus.valueOf(rs.getString("status"));
                Map<ApplicationStatus, Long> row = counted.get(jobId);
                if (row != null) {
                    totals.merge(jobId, rs.getLong("total"), Long::sum);
                    if (COUNTED.contains(status)) row.put(status, rs.getLong("total"));
                }
            }, ids.toArray());

        Map<UUID, long[]> inviteCounts = new LinkedHashMap<>();
        invitations.countByJobIds(ids, InvitationStatus.APPLIED)
            .forEach(c -> inviteCounts.put(c.getJobId(), new long[] {c.getTotal(), c.getAppliedCount()}));

        return new JobStatsList(ids.stream().map(id -> {
            long[] invites = inviteCounts.getOrDefault(id, new long[] {0L, 0L});
            return new JobStats(id, counted.get(id), invites[0], invites[1], totals.getOrDefault(id, 0L));
        }).toList());
    }

    @GetMapping("/exists")
    @PreAuthorize("hasAnyRole('HR','STAFF')")
    public Exists exists(@RequestParam(required = false) UUID jobId, @RequestParam(required = false) UUID userId,
        @RequestHeader(value = "X-Internal-Key", required = false) String provided) {
        verify(provided);
        if (jobId == null || userId == null) throw new BadRequestException("Thiếu jobId hoặc userId");
        return new Exists(applications.existsByJobIdAndUserId(jobId, userId));
    }

    private void verify(String provided) {
        if (key == null || key.isBlank() || provided == null || !MessageDigest.isEqual(
            key.getBytes(StandardCharsets.UTF_8), provided.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service key");
        }
    }

    public record MembersRequest(UUID jobId, List<UUID> userIds) {}
    public record MembersResponse(List<UUID> userIds) {}

    @org.springframework.web.bind.annotation.PostMapping("/members")
    @PreAuthorize("hasAnyRole('HR','STAFF')")
    public MembersResponse members(@org.springframework.web.bind.annotation.RequestBody MembersRequest request,
        @RequestHeader(value="X-Internal-Key",required=false) String provided) {
        verify(provided);
        if(request.jobId()==null || request.userIds()==null || request.userIds().size()>100 || request.userIds().stream().anyMatch(java.util.Objects::isNull))
            throw new BadRequestException("jobId và tối đa 100 userIds là bắt buộc.");
        var ids=request.userIds().stream().distinct().toList();
        if(ids.isEmpty())return new MembersResponse(List.of());
        return new MembersResponse(jdbc.query("select distinct user_id from recruitment.applications where job_id=? and user_id in ("
            +String.join(",",java.util.Collections.nCopies(ids.size(),"?"))+") order by user_id",
            (rs,i)->rs.getObject("user_id",UUID.class),java.util.stream.Stream.concat(java.util.stream.Stream.of(request.jobId()),ids.stream()).toArray()));
    }
}
