package com.rikkei.jobs.company.dto.request;

/** Lời nhắn HR viết cho ứng viên. Bắt buộc có người viết: không cho gửi hàng loạt bằng một cú bấm. */
public record InviteCandidateRequest(String message) {}
