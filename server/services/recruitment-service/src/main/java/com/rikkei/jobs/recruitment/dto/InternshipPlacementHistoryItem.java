package com.rikkei.jobs.recruitment.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.rikkei.jobs.recruitment.entity.InternshipPlacement;

/** Additive read projection: the original placement fields stay at the top level. */
public record InternshipPlacementHistoryItem(@JsonUnwrapped InternshipPlacement placement,
    String fullName, String jobTitle, String companyName, String batchName) {}
