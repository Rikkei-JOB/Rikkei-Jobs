package com.rikkei.jobs.profile.client;

import com.rikkei.jobs.profile.dto.InternshipDetailResponse.MentorFeedback;
import java.util.UUID;

public interface InternshipFeedbackClient {
  MentorFeedback lookup(UUID userId, String pmBatchId);
}
