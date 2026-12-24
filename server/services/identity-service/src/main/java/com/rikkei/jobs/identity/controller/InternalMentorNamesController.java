package com.rikkei.jobs.identity.controller;

import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.identity.repository.UserRepository;
import jakarta.validation.constraints.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/** Protected by the existing InternalKeyFilter. Internal projection, never gateway-routed. */
@RestController
@Validated
@RequiredArgsConstructor
public class InternalMentorNamesController {
  private final UserRepository users;

  public record MentorName(String email, String fullName) {}

  @PostMapping("/internal/users/mentor-names")
  public List<MentorName> lookup(
      @RequestBody @Size(min = 1, max = 100) List<@NotBlank @Email String> emails) {
    var normalized =
        emails.stream().map(s -> s.strip().toLowerCase(Locale.ROOT)).distinct().toList();
    return users.findAllByEmailInAndRole(normalized, Role.MENTOR).stream()
        .map(u -> new MentorName(u.getEmail(), u.getFullName()))
        .toList();
  }
}
