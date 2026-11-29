package com.rikkei.jobs.recruitment.dto.response;

import java.util.List;
import java.util.UUID;

/**
 * {@code reason} chỉ nhận null, NOT_ACCEPTING hoặc ALREADY_INVITED — không bao giờ tiết lộ gì hơn.
 *
 * <p>{@code applied} đi kèm ở đây để company không phải hỏi "người này nộp đơn chưa" một lần cho mỗi ứng viên.
 * {@code quotaFull} là chuyện của JD chứ không của ứng viên, nên nói thẳng được mà không lộ gì.
 */
public record InvitabilityResponse(List<Item> items, boolean quotaFull) {
    public record Item(UUID userId, boolean invitable, String reason, boolean applied) {}
}
