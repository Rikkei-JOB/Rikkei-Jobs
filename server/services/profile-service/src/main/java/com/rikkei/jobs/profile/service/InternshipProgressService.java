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
    private final InternshipTaskRepository tasks;

    public List<InternshipProgress> lookup(List<InternshipKey> keys) {
        if (keys.isEmpty()) return List.of();
        Set<InternshipKey> requested = new HashSet<>(keys);
        var periods = internships.findAllByUserIdIn(keys.stream().map(InternshipKey::userId).collect(Collectors.toSet()))
            .stream().filter(i -> requested.contains(new InternshipKey(i.getUserId(), i.getBatchId()))).toList();
        Map<InternshipKey, Internship> byKey = periods.stream().collect(Collectors.toMap(
            i -> new InternshipKey(i.getUserId(), i.getBatchId()), i -> i));
        var accepted = periods.isEmpty() ? Map.<UUID,List<InternshipTask>>of()
            : tasks.findAllByInternshipIdIn(periods.stream().map(Internship::getId).toList()).stream()
                .filter(t -> t.getAcceptedAt() != null)
                .collect(Collectors.groupingBy(InternshipTask::getInternshipId));
        return keys.stream().map(key -> {
            Internship period = byKey.get(key);
            if (period == null) return new InternshipProgress(key.userId(),key.batchId(),null,null,0,null,null,false);
            var list = accepted.getOrDefault(period.getId(),List.of());
            var scores = list.stream().map(InternshipTask::getAcceptedScore).filter(Objects::nonNull).toList();
            BigDecimal mean = scores.isEmpty() ? null : scores.stream().reduce(BigDecimal.ZERO,BigDecimal::add)
                .divide(BigDecimal.valueOf(scores.size()),2,RoundingMode.HALF_UP);
            return new InternshipProgress(key.userId(),key.batchId(),period.getBatchName(),period.getMentorEmail(),
                list.size(),mean,period.getSyncedAt(),true);
        }).toList();
    }
}
