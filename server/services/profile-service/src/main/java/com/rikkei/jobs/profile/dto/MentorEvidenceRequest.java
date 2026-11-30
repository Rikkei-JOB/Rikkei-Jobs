package com.rikkei.jobs.profile.dto;

import java.util.List;

/** Nhóm bằng chứng của một phiếu đánh giá; ghi lại cùng evaluationRef sẽ thay thế cả nhóm. */
public record MentorEvidenceRequest(String evaluationRef, List<MentorSkillRecord> records) { }
