package com.rikkei.jobs.company.service.impl;

import com.rikkei.jobs.common.pagination.PageBounds;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.dto.response.ShortlistEntryResponse;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.entity.Shortlist;
import com.rikkei.jobs.company.repository.JobRepository;
import com.rikkei.jobs.company.repository.ShortlistRepository;
import com.rikkei.jobs.company.service.CompanyService;
import com.rikkei.jobs.company.service.ShortlistService;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ShortlistServiceImpl implements ShortlistService {

    private final ShortlistRepository shortlists;
    private final JobRepository jobs;
    private final CompanyService companies;
    private final Clock clock;

    @Override
    @Transactional
    public void add(UUID hrUserId, UUID jobId, UUID candidateId) {
        UUID companyJob = writableJob(hrUserId, jobId);
        Shortlist entry = new Shortlist();
        entry.setId(UUID.randomUUID());
        entry.setJobId(companyJob);
        entry.setUserId(candidateId);
        entry.setCreatedBy(hrUserId);
        entry.setCreatedAt(clock.instant());
        try {
            shortlists.saveAndFlush(entry);
        } catch (DataIntegrityViolationException e) {
            throw new CompanyException(CompanyErrorCode.SHORTLIST_DUPLICATE);
        }
    }

    @Override
    @Transactional
    public void remove(UUID hrUserId, UUID jobId, UUID candidateId) {
        shortlists.deleteByJobIdAndUserId(writableJob(hrUserId, jobId), candidateId);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ShortlistEntryResponse> list(UUID hrUserId, UUID jobId, int page, int size) {
        UUID ownJob = ownJob(companies.findMine(hrUserId), jobId);
        Page<Shortlist> found = shortlists.findByJobId(ownJob,
            PageRequest.of(PageBounds.index(page, size), size, Sort.by(Sort.Direction.DESC, "createdAt", "id")));
        List<ShortlistEntryResponse> items = found.getContent().stream()
            .map(s -> new ShortlistEntryResponse(s.getUserId(), s.getNote(), s.getCreatedAt()))
            .toList();
        return PageResponse.of(found, items);
    }

    /** Ghi thì công ty phải mở; đọc thì công ty khoá vẫn xem được, như mọi chỗ khác của DN-02. */
    private UUID writableJob(UUID hrUserId, UUID jobId) {
        Company company = companies.findMine(hrUserId);
        if (company.getStatus() == CompanyStatus.LOCKED) {
            throw new CompanyException(CompanyErrorCode.COMPANY_LOCKED);
        }
        return ownJob(company, jobId);
    }

    /** JD của công ty khác và id không tồn tại cho cùng một lỗi 404, như DN-02. */
    private UUID ownJob(Company company, UUID jobId) {
        return jobs.findByIdAndCompanyId(jobId, company.getId())
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy JD"))
            .getId();
    }
}
