package com.rikkei.jobs.ai.client;

import com.rikkei.jobs.ai.config.AiProvider;
import com.rikkei.jobs.common.config.exception.BadRequestException;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;

/**
 * Địa chỉ API do quản trị gõ. Địa chỉ này nhận cả API key lẫn nội dung gửi AI, và do máy chủ gọi, nên chỉ nhận https
 * và chặn mạng nội bộ. Client không theo chuyển hướng.
 * shortcut: chỉ phân giải tên miền lúc lưu; cần chặn cả tên miền đổi IP về sau thì kiểm lại ở mỗi lần gọi.
 */
public record AiBaseUrl(AiProvider provider, String url) {

    public static AiBaseUrl parse(String input) {
        String url = input == null ? "" : input.trim().replaceFirst("/chat/completions/?$", "").replaceFirst("/+$", "");
        if (!url.matches("(?i)https://[a-z0-9.-]+(:\\d{1,5})?(/[A-Za-z0-9._~/-]*)?")) {
            throw new BadRequestException("Địa chỉ API phải có dạng https://…, ví dụ https://api.groq.com/openai/v1.");
        }
        String host = URI.create(url).getHost();
        if (host == null) {
            throw new BadRequestException("Địa chỉ API không hợp lệ.");
        }
        // Ba hãng có định dạng riêng: nhận theo tên miền, luôn dùng đúng địa chỉ gốc của hãng.
        return Arrays.stream(AiProvider.values())
                .filter(p -> p.baseUrl() != null && URI.create(p.baseUrl()).getHost().equalsIgnoreCase(host))
                .findFirst()
                .map(p -> new AiBaseUrl(p, p.baseUrl()))
                .orElseGet(() -> {
                    requirePublic(host);
                    return new AiBaseUrl(AiProvider.CUSTOM, url);
                });
    }

    private static void requirePublic(String host) {
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new BadRequestException("Không tìm thấy máy chủ " + host + ". Kiểm tra lại địa chỉ API.");
        }
        if (Arrays.stream(addresses).anyMatch(AiBaseUrl::isInternal)) {
            throw new BadRequestException("Địa chỉ API không được trỏ vào mạng nội bộ.");
        }
    }

    static boolean isInternal(InetAddress a) {
        byte[] b = a.getAddress();
        boolean carrierNat = b.length == 4 && b[0] == 100 && (b[1] & 0xC0) == 64;
        boolean uniqueLocalV6 = b.length == 16 && (b[0] & 0xFE) == 0xFC;
        return a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                || a.isMulticastAddress() || carrierNat || uniqueLocalV6;
    }
}
