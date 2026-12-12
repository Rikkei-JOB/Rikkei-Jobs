package com.rikkei.jobs.profile.util;

import java.util.regex.Pattern;

/** Contact masking for the anonymous IOC projection; private source text is unchanged. */
public final class PublicContactRedactor {
  private static final Pattern EMAIL =
      Pattern.compile("[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}", Pattern.CASE_INSENSITIVE);
  private static final Pattern PHONE =
      Pattern.compile(
          "(?<![\\p{L}\\p{N}])(?:0|\\+\\d{1,3})(?:[ .()\\-]*\\d){8,12}(?![\\p{L}\\p{N}])");

  private PublicContactRedactor() {}

  public static String redact(String text) {
    if (text == null) return null;
    return PHONE
        .matcher(EMAIL.matcher(text).replaceAll("[Đã ẩn liên hệ]"))
        .replaceAll("[Đã ẩn liên hệ]");
  }
}
