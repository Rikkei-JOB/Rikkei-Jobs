package com.rikkei.jobs.profile;

import static org.assertj.core.api.Assertions.*;

import com.rikkei.jobs.common.dto.response.PageResponse;
import com.rikkei.jobs.profile.dto.*;
import com.rikkei.jobs.profile.dto.InternshipDetailResponse.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class PublicInternshipContactProjectionTest {
  @Test
  void publicProjectionMasksEmbeddedContactWhileKeepingPrivateSource() {
    String contact = "Liên hệ an@example.test hoặc 0912345678 / +84 912 345 678";
    var original =
        new InternshipDetailResponse(
            UUID.randomUUID(),
            "PM-A",
            "IOC",
            null,
            "Project",
            "mentor@example.test",
            null,
            null,
            null,
            "IN_PROGRESS",
            "lms-pm",
            Instant.now(),
            new Summary(1, null),
            List.of(),
            new PageResponse<>(
                List.of(new AcceptedTask(UUID.randomUUID(), contact, null, Instant.now())),
                1,
                1,
                20),
            new MentorFeedback(
                "AVAILABLE", List.of(new MentorComment("Mentor", contact, Instant.now()))));
    var visible = PublicInternshipDetailResponse.from(original, "Mentor");
    assertThat(visible.tasks().items().getFirst().title())
        .doesNotContain("an@example.test", "0912345678", "+84 912 345 678");
    assertThat(visible.mentorFeedback().items().getFirst().overallComment())
        .doesNotContain("an@example.test", "0912345678", "+84 912 345 678");
    assertThat(original.tasks().items().getFirst().title()).isEqualTo(contact);
    assertThat(original.mentorFeedback().items().getFirst().overallComment()).isEqualTo(contact);
  }

  @Test
  void publicCardsMaskMetadataAndKeepDateLabels() {
    var card =
        new PublicInternshipDetailResponse.Card(
            UUID.randomUUID(),
            "PM-A",
            "IOC an@example.test",
            null,
            "Gọi 0912345678",
            "Mentor",
            null,
            null,
            null,
            0,
            "IN_PROGRESS",
            "lms-pm",
            Instant.now());
    assertThat(card.batchName()).doesNotContain("an@example.test");
    assertThat(card.topicName()).doesNotContain("0912345678");
  }
}
