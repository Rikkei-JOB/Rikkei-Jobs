package com.rikkei.jobs.learning.service.impl;

import com.rikkei.jobs.learning.dto.response.TargetPositionResponse;
import com.rikkei.jobs.learning.mapper.TargetMapper;
import com.rikkei.jobs.learning.repository.PositionSkillRepository;
import com.rikkei.jobs.learning.repository.TargetPositionRepository;
import com.rikkei.jobs.learning.service.TargetPositionService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Triển khai dịch vụ đọc danh sách vị trí mục tiêu mẫu kèm số kỹ năng yêu cầu. */
@Service
@RequiredArgsConstructor
public class TargetPositionServiceImpl implements TargetPositionService {

    private final TargetPositionRepository targetPositionRepository;
    private final PositionSkillRepository positionSkillRepository;
    private final TargetMapper targetMapper;

    @Override
    @Transactional(readOnly = true)
    public List<TargetPositionResponse> positions() {
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : positionSkillRepository.countSkillsByPosition()) {
            counts.put((UUID) row[0], (Long) row[1]);
        }
        return targetPositionRepository.findAll(Sort.by("id")).stream()
                .map(position -> {
                    long count = counts.getOrDefault(position.getId(), 0L);
                    return targetMapper.toResponse(position, Math.toIntExact(count));
                })
                .toList();
    }
}
