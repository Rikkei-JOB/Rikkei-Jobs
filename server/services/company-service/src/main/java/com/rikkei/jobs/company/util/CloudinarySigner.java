package com.rikkei.jobs.company.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Tính chữ ký SHA-1 cho tham số upload có chữ ký của Cloudinary (DN-01/DN-02). */
public final class CloudinarySigner {

    private CloudinarySigner() {
    }

    /**
     * Ký bảng tham số theo chuẩn Cloudinary: sắp khoá tăng dần theo bảng chữ cái,
     * nối {@code key=value} bằng {@code &}, ghép {@code apiSecret} vào cuối không có dấu phân cách,
     * băm SHA-1 trên UTF-8 và trả chuỗi hex chữ thường.
     */
    public static String sign(Map<String, String> params, String apiSecret) {
        Map<String, String> sorted = new TreeMap<>(params);
        String toSign = sorted.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + entry.getValue())
                .collect(Collectors.joining("&")) + apiSecret;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-1")
                    .digest(toSign.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Không tìm thấy thuật toán băm SHA-1", e);
        }
    }
}
