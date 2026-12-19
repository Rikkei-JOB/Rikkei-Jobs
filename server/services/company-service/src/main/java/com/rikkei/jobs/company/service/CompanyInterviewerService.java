package com.rikkei.jobs.company.service;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.company.client.IdentityClient;
import com.rikkei.jobs.company.dto.response.CompanyInterviewerResponse;
import com.rikkei.jobs.company.entity.CompanyHr;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.repository.CompanyHrRepository;
import com.rikkei.jobs.company.repository.CompanyRepository;
import jakarta.validation.Validator;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class CompanyInterviewerService {
    private static final int LOOKUP_LIMIT = 100;
    private final CompanyHrRepository memberships;
    private final CompanyRepository companies;
    private final IdentityClient identity;
    private final Validator validator;

    public List<CompanyInterviewerResponse> listForHr(UUID userId) {
        var membership = memberships.findById(userId)
            .filter(hr -> hr.getLockedAt() == null).orElseThrow(CompanyInterviewerService::notFound);
        UUID companyId = membership.getCompanyId();
        requireActiveCompany(companyId);
        var ids = memberships.findByCompanyId(companyId).stream()
            .filter(hr -> hr.getLockedAt() == null).map(CompanyHr::getUserId).toList();
        return IntStream.iterate(0, start -> start < ids.size(), start -> start + LOOKUP_LIMIT)
            .mapToObj(start -> ids.subList(start, Math.min(start + LOOKUP_LIMIT, ids.size())))
            .flatMap(batch -> lookup(companyId, batch).stream())
            .sorted(Comparator.comparing(CompanyInterviewerResponse::fullName,
                    Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
                .thenComparing(CompanyInterviewerResponse::email, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(CompanyInterviewerResponse::id))
            .toList();
    }

    public CompanyInterviewerResponse resolve(UUID companyId, UUID interviewerId) {
        requireActiveCompany(companyId);
        memberships.findById(interviewerId)
            .filter(hr -> companyId.equals(hr.getCompanyId()) && hr.getLockedAt() == null)
            .orElseThrow(CompanyInterviewerService::notFound);
        return lookup(companyId, List.of(interviewerId)).stream().findFirst()
            .orElseThrow(CompanyInterviewerService::notFound);
    }

    private List<CompanyInterviewerResponse> lookup(UUID companyId, List<UUID> ids) {
        var expectedIds = new HashSet<>(ids);
        return identity.lookupUsers(ids).stream()
            .filter(user -> "ACTIVE".equals(user.status()) && user.role() == Role.HR
                && companyId.equals(user.companyId()) && expectedIds.contains(user.userId()))
            .map(user -> new CompanyInterviewerResponse(user.userId(), user.fullName(),
                user.email() == null ? null : user.email().strip()))
            .filter(user -> validator.validate(user).isEmpty())
            .toList();
    }

    private void requireActiveCompany(UUID companyId) {
        companies.findById(companyId).filter(company -> company.getStatus() == CompanyStatus.ACTIVE)
            .orElseThrow(CompanyInterviewerService::notFound);
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Không tìm thấy HR đang hoạt động trong công ty.");
    }
}
