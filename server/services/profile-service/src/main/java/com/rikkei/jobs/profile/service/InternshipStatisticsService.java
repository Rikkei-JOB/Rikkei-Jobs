package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.profile.dto.InternshipDetailResponse.*;
import com.rikkei.jobs.profile.entity.Internship;
import com.rikkei.jobs.profile.repository.InternshipStatisticsRepository;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class InternshipStatisticsService {
  private final InternshipStatisticsRepository repository;

  public Map<UUID, Summary> summary(Collection<UUID> ids) {
    return repository.summary(ids);
  }

  public PageResponse<AcceptedTask> acceptedTasks(UUID id, int page, int size) {
    validatePage(page, size);
    return repository.acceptedTasks(id, page, size);
  }

  public static void validatePage(int page, int size) {
    if (page < 1 || size < 1 || size > 100)
      throw new BadRequestException("page phải >= 1, size từ 1 đến 100");
  }

  private LocalDate monday(LocalDate day) {
    return day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
  }

  public List<WeeklyAcceptedTasks> weeks(Internship period, LocalDate today) {
    var data = repository.weeks(period.getId());
    LocalDate first = period.getStartDate(),
        last = period.getFinalScore() == null ? today : period.getEndDate();
    if (first != null && first.isAfter(today) && data.isEmpty()) return List.of();
    if (first == null && !data.isEmpty()) first = data.getFirst().weekStart();
    if (last == null) last = data.isEmpty() ? first : data.getLast().weekStart();
    if (!data.isEmpty()) {
      if (first == null || data.getFirst().weekStart().isBefore(monday(first)))
        first = data.getFirst().weekStart();
      if (last == null || data.getLast().weekStart().isAfter(monday(last)))
        last = data.getLast().weekStart();
    }
    if (first == null || last == null) return List.of();
    first = monday(first);
    last = monday(last);
    if (last.isBefore(first)) last = first;
    Map<LocalDate, Long> counts = new HashMap<>();
    data.forEach(w -> counts.put(w.weekStart(), w.acceptedTaskCount()));
    List<WeeklyAcceptedTasks> result = new ArrayList<>();
    for (LocalDate day = first; !day.isAfter(last); day = day.plusWeeks(1))
      result.add(new WeeklyAcceptedTasks(day, counts.getOrDefault(day, 0L)));
    return result;
  }
}
