package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.common.config.exception.*;
import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.recruitment.dto.CompanyInternDetailResponse;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CompanyInternDetailService {
  private final JdbcTemplate jdbc;
  private final InternshipProgressClient progress;
  private final IdentityCandidateClient identities;

  private record Placement(UUID id, String batchId, String jobTitle) {}

  public CompanyInternDetailResponse get(UUID companyId, UUID userId, int page, int size) {
    if (companyId == null) throw new ForbiddenException("Tài khoản chưa liên kết doanh nghiệp");
    InternshipPlacementQueryService.validatePage(page, size);
    var rows =
        jdbc.query(
            "SELECT p.id,p.batch_id,a.job_title FROM recruitment.internship_placements p JOIN"
                + " recruitment.applications a ON a.id=p.application_id WHERE p.user_id=? AND"
                + " p.status='PLACED' AND a.company_id=?",
            (rs, n) -> new Placement(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)),
            userId,
            companyId);
    if (rows.isEmpty()) throw new ResourceNotFoundException("Không tìm thấy thực tập sinh");
    var placement = rows.getFirst();
    var identity = identities.get(userId);
    String status;
    com.fasterxml.jackson.databind.JsonNode detail = null;
    try {
      var result = progress.detail(userId, placement.batchId(), page, size);
      status = result.available() ? "AVAILABLE" : "NOT_SYNCED";
      detail = result.detail();
    } catch (RecruitmentDependencyException ex) {
      status = "UNAVAILABLE";
    }
    return new CompanyInternDetailResponse(
        placement.id(),
        userId,
        identity.fullName(),
        placement.jobTitle(),
        placement.batchId(),
        status,
        detail);
  }
}
