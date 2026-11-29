package com.rikkei.jobs.recruitment.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Một lời mời như ứng viên thấy. Không có trường nào nhận diện người gửi: hệ thống chưa từng lộ danh tính
 * nhân viên cho ứng viên, và DN-03 không mở tiền lệ đó.
 */
public record InvitationItemResponse(UUID id, UUID jobId, String jobTitle, String companyName,
                                     String jobLevel, LocalDate jobDeadline, String message, int matchScore,
                                     String status, boolean expired, Instant createdAt, Instant respondedAt,
                                     String applyHref) {}
