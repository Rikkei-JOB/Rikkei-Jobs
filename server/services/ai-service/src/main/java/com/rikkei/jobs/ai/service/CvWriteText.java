package com.rikkei.jobs.ai.service;

import com.rikkei.jobs.ai.client.MockAiClient;
import com.rikkei.jobs.ai.client.ProfileCvClient.Cv;
import com.rikkei.jobs.ai.client.ProfileCvClient.Item;
import com.rikkei.jobs.ai.entity.AiDraft.Section;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** Dựng dữ kiện, prompt và làm sạch câu trả lời cho AI-02. */
final class CvWriteText {

    /** Bằng giới hạn cột cv_texts.content ở profile-service. */
    static final int MAX_LENGTH = 5000;

    private CvWriteText() {
    }

    /** Kỹ năng đã xác thực, dự án, thực tập, học vấn đang hiện trên CV. Không có tên, liên hệ, hay kỹ năng tự khai. */
    static String summaryEvidence(Cv cv) {
        List<String> lines = new ArrayList<>();
        String skills = shown(cv, "SKILLS").stream().filter(i -> Boolean.TRUE.equals(i.verified()))
                .map(i -> i.profileDetail() == null ? i.title()
                        : i.title() + " (" + i.profileDetail().replace("Đã xác thực · ", "") + ")")
                .collect(Collectors.joining("; "));
        if (!skills.isEmpty()) {
            lines.add("Kỹ năng đã xác thực: " + skills);
        }
        shown(cv, "INTERNSHIP").forEach(i -> lines.add(block("Thực tập", "vai trò", i)));
        shown(cv, "PROJECTS").forEach(i -> lines.add(block("Dự án", "vai trò", i)));
        shown(cv, "EDUCATION").forEach(i -> lines.add(block("Học vấn", "ngành", i)));
        if (lines.isEmpty()) {
            throw new BadRequestException("CV chưa có kỹ năng đã xác thực, dự án, thực tập hay học vấn để AI viết.");
        }
        return String.join("\n", lines);
    }

    /** Chỉ dữ kiện của chính dự án, để mô hình không gán kỹ năng học ở nơi khác cho dự án này. */
    static String projectEvidence(Cv cv, UUID projectId) {
        return cv.sections().stream().filter(s -> s.section().equals("PROJECTS") || s.section().equals("INTERNSHIP"))
                .flatMap(s -> s.items().stream().filter(i -> i.id().equals(projectId)).map(i -> {
                    if (i.profileDetail() == null || i.profileDetail().isBlank()) {
                        throw new BadRequestException("Dự án chưa có mô tả hoặc công nghệ, hãy bổ sung trong hồ sơ trước.");
                    }
                    return block(s.section().equals("PROJECTS") ? "Dự án" : "Thực tập", "vai trò", i);
                }))
                .findFirst().orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy dự án trong CV."));
    }

    static String prompt(Section section, String position, List<String> emphasized, String evidence) {
        StringBuilder sb = new StringBuilder("Bạn là trợ lý viết CV. Viết bằng tiếng Việt ")
                .append(section == Section.SUMMARY
                        ? MockAiClient.CV_SUMMARY + ", một đoạn văn tối đa 80 từ."
                        : "mô tả một dự án trong CV, 2 đến 4 câu ngắn, mỗi câu một dòng.")
                .append("""

                        Chỉ dùng dữ kiện trong phần dữ liệu hồ sơ bên dưới. Không thêm công nghệ, kỹ năng, con số, tên công ty \
                        hay thành tích không có trong đó. Chỉ trả về văn bản thuần: không tiêu đề, không markdown, không gạch đầu dòng.
                        """);
        if (position != null && !position.isBlank()) {
            sb.append("Vị trí ứng tuyển: ").append(position).append(".\n");
        }
        if (!emphasized.isEmpty()) {
            sb.append("Nhấn vào kỹ năng nhà tuyển dụng cần: ").append(String.join(", ", emphasized)).append(".\n");
        }
        return sb.append(MockAiClient.CV_DATA).append(evidence).toString();
    }

    /** Mô hình hay trả về markdown dù đã dặn; mỗi dòng sẽ thành một gạch đầu dòng trên PDF. */
    static String clean(String reply) {
        String text = reply.lines()
                .map(l -> l.replace("**", "").replaceFirst("^\\s*(?:[-*•]|\\d+[.)])\\s+", "").strip())
                .filter(l -> !l.isEmpty())
                .collect(Collectors.joining("\n"));
        return text.length() <= MAX_LENGTH ? text : text.substring(0, MAX_LENGTH);
    }

    private static List<Item> shown(Cv cv, String section) {
        return cv.sections().stream().filter(s -> s.section().equals(section) && s.included())
                .flatMap(s -> s.items().stream()).filter(Item::selected).toList();
    }

    private static String block(String kind, String subtitleLabel, Item i) {
        StringBuilder sb = new StringBuilder(kind).append(": ").append(i.title());
        if (i.subtitle() != null && !i.subtitle().isBlank()) {
            sb.append("; ").append(subtitleLabel).append(": ").append(i.subtitle());
        }
        if (i.period() != null) {
            sb.append("; thời gian: ").append(i.period());
        }
        if (i.profileDetail() != null && !i.profileDetail().isBlank()) {
            sb.append('\n').append(i.profileDetail());
        }
        return sb.toString();
    }
}
