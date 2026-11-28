package com.rikkei.jobs.recruitment.dto.response;

import java.util.List;
import java.util.UUID;

/** {@code reason} chỉ nhận null, NOT_ACCEPTING hoặc ALREADY_INVITED — không tiết lộ gì hơn. */
public record InvitabilityResponse(List<Item> items) {
    public record Item(UUID userId, boolean invitable, String reason) {}
}
