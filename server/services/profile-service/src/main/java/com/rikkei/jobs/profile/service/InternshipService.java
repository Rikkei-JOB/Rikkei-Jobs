package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.profile.dto.InternshipResponse;
import com.rikkei.jobs.profile.entity.Internship;
import com.rikkei.jobs.profile.entity.InternshipTask;
import com.rikkei.jobs.profile.repository.*;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service @RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class InternshipService {
    private final InternshipRepository internships;
    private final InternshipStatisticsService statistics;
    private final CandidateProfileRepository profiles;
    public List<InternshipResponse> mine(UUID owner) {
        var list = internships.findAllByUserId(owner);
        if (list.isEmpty()) return List.of();
        var counts = statistics.summary(list.stream().map(Internship::getId).toList());
        return list.stream().sorted(Comparator.comparing(Internship::getStartDate,
                Comparator.nullsLast(Comparator.reverseOrder())).thenComparing(Internship::getId))
            .map(i -> new InternshipResponse(i.getId(),i.getBatchId(),i.getBatchName(),i.getGroupName(),i.getTopicName(),
                i.getMentorEmail(),i.getStartDate(),i.getEndDate(),i.getFinalScore(),counts.getOrDefault(i.getId(),new com.rikkei.jobs.profile.dto.InternshipDetailResponse.Summary(0,null)).acceptedTaskCount(),i.getSyncedAt(),counts.getOrDefault(i.getId(),new com.rikkei.jobs.profile.dto.InternshipDetailResponse.Summary(0,null)).provisionalScore())).toList();
    }
    public List<InternshipResponse> ofUser(UUID owner,UUID viewer) {
        if (viewer==null || (!owner.equals(viewer) && !profiles.isPublic(owner)))
            throw new ResourceNotFoundException("Không tìm thấy hồ sơ");
        return mine(owner);
    }
}
