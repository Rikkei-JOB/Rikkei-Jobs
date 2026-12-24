package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.common.pagination.PageBounds;

import com.rikkei.jobs.recruitment.dto.response.OfferLocationResponse;
import com.rikkei.jobs.common.config.security.principle.AuthPrincipal;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.common.config.exception.ForbiddenException;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.recruitment.dto.response.OfferResponse;
import com.rikkei.jobs.recruitment.repository.ApplicationRepository;
import com.rikkei.jobs.recruitment.repository.OfferRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class OfferQueryService {
    private final OfferRepository offers;
    private final ApplicationRepository applications;
    private final OfferLocationService locations;

    public OfferLocationResponse location(
        AuthPrincipal actor, UUID applicationId) {
        if (actor == null || actor.getRole() != Role.HR)
            throw new ForbiddenException("Chỉ HR được xem địa điểm offer.");
        var application = applications.findById(applicationId)
            .filter(a -> a.getCompanyId().equals(actor.getCompanyId()))
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy đơn ứng tuyển."));
        return locations.options(application.getJobId(), application.getCompanyId());
    }

    @Transactional(readOnly = true)
    public PageResponse<OfferResponse> listOwn(UUID userId, int page, int size) {
        if (page < 1 || size < 1 || size > 100) throw new BadRequestException("page/size không hợp lệ.");
        var result = offers.findByOwner(userId, PageRequest.of(PageBounds.index(page, size), size,
            Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return PageResponse.of(result, result.getContent().stream().map(OfferResponse::from).toList());
    }

    @Transactional(readOnly = true)
    public OfferResponse getOwn(UUID userId, UUID offerId) {
        var offer = offers.findById(offerId)
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy offer."));
        var application = applications.findById(offer.getApplicationId())
            .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy offer."));
        if (!application.getUserId().equals(userId)) throw new ResourceNotFoundException("Không tìm thấy offer.");
        return OfferResponse.from(offer);
    }
}
