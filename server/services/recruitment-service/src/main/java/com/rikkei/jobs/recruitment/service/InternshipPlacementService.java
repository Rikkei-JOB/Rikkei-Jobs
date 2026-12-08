package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.common.config.exception.*;
import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.entity.*;
import com.rikkei.jobs.recruitment.repository.*;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class InternshipPlacementService {
    private final ApplicationRepository applications;
    private final InternshipPlacementRepository placements;
    private final InternshipJobClient jobs;
    private final LmsIdentityClient identity;
    private final InternshipPmClient pm;

    @Transactional
    public InternshipPlacement place(UUID staffId,UUID jobId,UUID userId,String batchId) {
        var locked=applications.findAllForUserUpdate(userId);
        var job=jobs.get(jobId);
        if (!"INTERNSHIP".equals(job.type()) || !"APPROVED".equals(job.status()))
            throw new ConflictException("JD phải là nhu cầu thực tập đã duyệt");
        var application=locked.stream().filter(a -> jobId.equals(a.getJobId()) && a.getStatus()==ApplicationStatus.HIRED)
            .findFirst().orElseThrow(()->new ConflictException("Ứng viên chưa có đơn HIRED của JD này"));
        if (!job.companyId().equals(application.getCompanyId()))
            throw new ConflictException("Doanh nghiệp của đơn không khớp JD");
        if (placements.existsByUserIdAndStatus(userId,"PLACED"))
            throw new ConflictException("Ứng viên đang có phân công thực tập; hãy hủy trước khi ghép lại");
        String lmsId=identity.lmsUserId(userId);
        pm.ensureMember(batchId,lmsId);
        var placement=new InternshipPlacement();
        placement.setId(UUID.randomUUID());placement.setJobId(jobId);placement.setUserId(userId);
        placement.setApplicationId(application.getId());placement.setBatchId(batchId);
        placement.setStatus("PLACED");placement.setPlacedBy(staffId);placement.setPlacedAt(Instant.now());
        return placements.saveAndFlush(placement);
    }

    @Transactional
    public InternshipPlacement cancel(UUID staffId,UUID placementId) {
        var placement=placements.findForUpdate(placementId)
            .orElseThrow(()->new ResourceNotFoundException("Không tìm thấy phân công"));
        if (!"CANCELLED".equals(placement.getStatus())) {
            placement.setStatus("CANCELLED");placement.setCancelledBy(staffId);placement.setCancelledAt(Instant.now());
        }
        return placement;
    }
}
