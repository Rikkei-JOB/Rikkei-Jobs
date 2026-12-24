package com.rikkei.jobs.assessment.controller;

import com.rikkei.jobs.assessment.dto.response.InternshipFeedbackResponse;
import com.rikkei.jobs.assessment.service.InternshipFeedbackService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class InternalInternshipFeedbackController {
  private final InternshipFeedbackService service;
  private final String key;

  public InternalInternshipFeedbackController(
      InternshipFeedbackService service, @Value("${app.internal.service-key:}") String key) {
    this.service = service;
    this.key = key;
  }

  public record Lookup(@NotNull UUID userId, @NotBlank @Size(max = 100) String pmBatchId) {}

  @PostMapping("/internal/internships/feedback")
  public InternshipFeedbackResponse feedback(
      @RequestHeader(value = "X-Internal-Key", required = false) String supplied,
      @Valid @RequestBody Lookup input) {
    if (key.isBlank()
        || supplied == null
        || !MessageDigest.isEqual(
            key.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8)))
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid internal service key");
    return service.lookup(input.userId(), input.pmBatchId());
  }
}
