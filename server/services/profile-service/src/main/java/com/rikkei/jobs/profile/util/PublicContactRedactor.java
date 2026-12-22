package com.rikkei.jobs.profile.util;

/** Compatibility facade for existing profile projections. */
public final class PublicContactRedactor {
  private PublicContactRedactor() {}

  public static String redact(String text) {
    return com.rikkei.jobs.common.privacy.PublicContactRedactor.redact(text);
  }
}
