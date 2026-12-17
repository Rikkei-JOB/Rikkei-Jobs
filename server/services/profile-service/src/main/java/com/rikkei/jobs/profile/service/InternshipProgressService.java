package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.profile.dto.InternshipProgressDtos.*;
import com.rikkei.jobs.profile.entity.*;
import com.rikkei.jobs.profile.repository.*;
import java.math.*;
import java.util.*;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service @RequiredArgsConstructor
@Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
public class InternshipProgressService {
    private final InternshipRepository internships;
    private final InternshipStatisticsService statistics;

    public List<InternshipProgress> lookup(List<InternshipKey> keys) {
        if (keys.isEmpty()) return List.of();
        Set<InternshipKey> requested = new HashSet<>(keys);
        var periods = internships.findAllByUserIdIn(keys.stream().map(InternshipKey::userId).collect(Collectors.toSet()))
            .stream().filter(i -> requested.contains(new InternshipKey(i.getUserId(), i.getBatchId()))).toList();
        Map<InternshipKey, Internship> byKey = periods.stream().collect(Collectors.toMap(
            i -> new InternshipKey(i.getUserId(), i.getBatchId()), i -> i));
        var summaries = statistics.summary(periods.stream().map(Internship::getId).toList());
        return keys.stream().map(key -> {
            Internship period = byKey.get(key);
            if (period == null) return new InternshipProgress(key.userId(),key.batchId(),null,null,null,null,null,false);
            var summary = summaries.getOrDefault(period.getId(),new com.rikkei.jobs.profile.dto.InternshipDetailResponse.Summary(0,null));
            return new InternshipProgress(key.userId(),key.batchId(),period.getBatchName(),period.getMentorEmail(),
                summary.acceptedTaskCount(),summary.provisionalScore(),period.getSyncedAt(),true);
        }).toList();
    }
}
