package com.rikkei.jobs.recruitment.entity;

/** Trạng thái lời mời ứng tuyển. "Hết hạn" không lưu ở đây mà suy ra từ job_deadline khi đọc. */
public enum InvitationStatus { SENT, APPLIED, DECLINED }
