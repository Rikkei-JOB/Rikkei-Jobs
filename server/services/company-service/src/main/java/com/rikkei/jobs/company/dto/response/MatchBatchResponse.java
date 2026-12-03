package com.rikkei.jobs.company.dto.response;
import java.time.Instant;
import java.util.*;
public record MatchBatchResponse(List<Item> items) {
    public record Item(UUID userId, int score, Instant computedAt, boolean stale) {}
}
