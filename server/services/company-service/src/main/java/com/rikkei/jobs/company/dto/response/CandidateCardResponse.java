package com.rikkei.jobs.company.dto.response;

import com.rikkei.jobs.company.dto.response.MatchResponse.SkillMatchResponse;
import java.util.List;
import java.util.UUID;

/**
 * DN-03: một ứng viên trên màn tìm kiếm của HR.
 *
 * <p>Không có email, số điện thoại, ngày sinh hay địa chỉ — UT-03 cấm đưa các trường này cho HR.
 * {@code met}/{@code missing} giữ đúng hình dạng của DN-06 để frontend dùng lại MatchScoreCard.
 *
 * <p>{@code invitableReason} là {@code NOT_ACCEPTING} cho cả năm lý do thuộc về ứng viên (chặn công ty,
 * tạm nghỉ, lệch cấp độ, đầy hộp lời mời, đang trong 30 ngày nguội): HR không được phân biệt chúng.
 */
public record CandidateCardResponse(UUID userId, String fullName, String avatarUrl, String headline,
                                    String program, String className, int matchScore, boolean belowMinimum,
                                    List<SkillMatchResponse> met, List<SkillMatchResponse> missing,
                                    boolean shortlisted, boolean invited, boolean applied,
                                    boolean invitable, String invitableReason) {}
