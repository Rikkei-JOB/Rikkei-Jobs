package com.rikkei.jobs.assessment.client;

import java.util.List;

/** Body của POST /internal/profiles/{userId}/mentor-skills; records rỗng nghĩa là xoá cả nhóm. */
public record MentorEvidenceRequest(String evaluationRef, List<MentorSkillRecord> records) {}
