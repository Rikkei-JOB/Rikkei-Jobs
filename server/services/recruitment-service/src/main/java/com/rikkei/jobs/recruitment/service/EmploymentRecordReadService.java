package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.recruitment.dto.response.EmploymentRecordResponse;
import com.rikkei.jobs.recruitment.entity.Application;
import com.rikkei.jobs.recruitment.entity.ApplicationStatus;
import com.rikkei.jobs.recruitment.entity.EmploymentRecord;
import com.rikkei.jobs.recruitment.repository.ApplicationRepository;
import com.rikkei.jobs.recruitment.repository.EmploymentRecordRepository;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class EmploymentRecordReadService {
    private final EmploymentRecordRepository records;
    private final ApplicationRepository applications;

    @Transactional(readOnly = true)
    public Instant confirmedAt(Application application) {
        if (application.getStatus() != ApplicationStatus.HIRED) return null;
        return records.findByApplicationId(application.getId()).map(EmploymentRecord::getConfirmedAt).orElse(null);
    }

    @Transactional(readOnly = true)
    public Map<UUID, Instant> confirmedAtByApplication(List<Application> applications) {
        var ids = applications.stream().filter(a -> a.getStatus() == ApplicationStatus.HIRED)
            .map(Application::getId).toList();
        if (ids.isEmpty()) return Map.of();
        return records.findByApplicationIdInAndConfirmedAtIsNotNull(ids).stream()
            .collect(Collectors.toMap(EmploymentRecord::getApplicationId, EmploymentRecord::getConfirmedAt));
    }

    @Transactional(readOnly = true)
    public List<EmploymentRecordResponse> listOwn(UUID userId) {
        return records.findByUserIdOrderByStartDateDesc(userId).stream().map(record -> {
            var application = applications.findById(record.getApplicationId()).orElseThrow();
            return EmploymentRecordResponse.from(record, application.getCompanyName());
        }).toList();
    }
}
