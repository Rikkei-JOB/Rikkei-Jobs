package com.rikkei.jobs.profile.service;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.profile.client.InternshipFeedbackClient;
import com.rikkei.jobs.profile.dto.*;
import com.rikkei.jobs.profile.dto.InternshipDetailResponse.*;
import com.rikkei.jobs.profile.entity.Internship;
import com.rikkei.jobs.profile.repository.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class InternshipDetailService {
  private final InternshipRepository periods;
  private final InternshipStatisticsService statistics;
  private final CandidateProfileRepository profiles;
  private final CvRepository cvs;
  private final PortfolioProjectRepository projects;
  private final InternshipFeedbackClient feedback;
  private final Clock clock;
  private final com.rikkei.jobs.profile.client.MentorDirectoryClient directory;

  public InternshipDetailService(
      com.rikkei.jobs.profile.client.MentorDirectoryClient directory,
      InternshipRepository periods,
      InternshipStatisticsService statistics,
      CandidateProfileRepository profiles,
      CvRepository cvs,
      PortfolioProjectRepository projects,
      InternshipFeedbackClient feedback,
      @Qualifier("skillProfileClock") Clock clock) {
    this.directory = directory;
    this.periods = periods;
    this.statistics = statistics;
    this.profiles = profiles;
    this.cvs = cvs;
    this.projects = projects;
    this.feedback = feedback;
    this.clock = clock;
  }

  private ResourceNotFoundException missing() {
    return new ResourceNotFoundException("Không tìm thấy thông tin thực tập");
  }

  public InternshipDetailResponse ofUser(
      UUID owner, UUID internshipId, UUID viewer, int page, int size) {
    if (viewer == null || (!owner.equals(viewer) && !profiles.isPublic(owner))) throw missing();
    InternshipStatisticsService.validatePage(page, size);
    var period =
        periods
            .findById(internshipId)
            .filter(i -> i.getUserId().equals(owner))
            .orElseThrow(this::missing);
    return detail(period, page, size);
  }

  public Optional<InternshipDetailResponse> forPlacement(
      UUID userId, String batchId, int page, int size) {
    InternshipStatisticsService.validatePage(page, size);
    return periods.findByUserIdAndBatchId(userId, batchId).map(p -> detail(p, page, size));
  }

  private InternshipDetailResponse detail(Internship p, int page, int size) {
    return new InternshipDetailResponse(
        p.getId(),
        p.getBatchId(),
        p.getBatchName(),
        p.getGroupName(),
        p.getTopicName(),
        p.getMentorEmail(),
        p.getStartDate(),
        p.getEndDate(),
        p.getFinalScore(),
        p.getFinalScore() == null ? "IN_PROGRESS" : "COMPLETED",
        "lms-pm",
        p.getSyncedAt(),
        statistics.summary(List.of(p.getId())).getOrDefault(p.getId(), new Summary(0, null)),
        statistics.weeks(p, LocalDate.now(clock.withZone(ZoneId.of("Asia/Ho_Chi_Minh")))),
        statistics.acceptedTasks(p.getId(), page, size),
        feedback.lookup(p.getUserId(), p.getBatchId()));
  }

  public PublicInternshipDetailResponse publicDetail(String token, UUID id, int page, int size) {
    var owner = publicOwner(token);
    var visible = visibleIds(owner);
    if (!visible.contains(id)) throw missing();
    InternshipStatisticsService.validatePage(page, size);
    var period =
        periods.findById(id).filter(p -> p.getUserId().equals(owner)).orElseThrow(this::missing);
    return PublicInternshipDetailResponse.from(
        detail(period, page, size), directory.name(period.getMentorEmail()));
  }

  private UUID publicOwner(String token) {
    var cv = cvs.findByPublicToken(token).orElseThrow(this::missing);
    if (!profiles.isPublic(cv.getUserId())) throw missing();
    return cv.getUserId();
  }

  private Set<UUID> visibleIds(UUID owner) {
    var ids = new HashSet<UUID>();
    projects.findAllByUserIdAndVisibleTrueOrderBySortOrderAscIdAsc(owner).stream()
        .filter(p -> p.isIoc())
        .forEach(p -> ids.add(p.getInternshipId()));
    return ids;
  }

  public List<PublicInternshipDetailResponse.Card> publicCards(UUID owner) {
    if (!profiles.isPublic(owner)) return List.of();
    var visible = visibleIds(owner);
    var list =
        periods.findAllByUserId(owner).stream()
            .filter(p -> visible.contains(p.getId()))
            .sorted(
                Comparator.comparing(
                        Internship::getStartDate, Comparator.nullsLast(Comparator.reverseOrder()))
                    .thenComparing(Internship::getId))
            .toList();
    var summary = statistics.summary(list.stream().map(Internship::getId).toList());
    var names = directory.names(list.stream().map(Internship::getMentorEmail).toList());
    return list.stream()
        .map(
            p ->
                new PublicInternshipDetailResponse.Card(
                    p.getId(),
                    p.getBatchId(),
                    p.getBatchName(),
                    p.getGroupName(),
                    p.getTopicName(),
                    names.getOrDefault(
                        p.getMentorEmail() == null
                            ? ""
                            : p.getMentorEmail().strip().toLowerCase(Locale.ROOT),
                        "Chưa có thông tin mentor"),
                    p.getStartDate(),
                    p.getEndDate(),
                    p.getFinalScore(),
                    summary.getOrDefault(p.getId(), new Summary(0, null)).acceptedTaskCount(),
                    p.getFinalScore() == null ? "IN_PROGRESS" : "COMPLETED",
                    "lms-pm",
                    p.getSyncedAt()))
        .toList();
  }
}
