"use client";

import { useState } from "react";
import { CLOUDINARY_IMAGE_URL, THUMB_TRANSFORM, cloudinaryVariant } from "@/schemas/image.schema";

interface CoverThumbnailProps {
  url?: string | null;
  className?: string;
}

/**
 * Ảnh đầu của JD thu nhỏ trên thẻ việc làm. URL không hợp lệ hoặc tải lỗi thì không hiện gì.
 * Ảnh trang trí, tên JD đã có ở link tiêu đề nên alt để trống.
 */
export function CoverThumbnail({ url, className }: CoverThumbnailProps) {
  const [failedUrl, setFailedUrl] = useState<string | null>(null);
  if (!url || !CLOUDINARY_IMAGE_URL.test(url) || failedUrl === url) return null;

  return (
    // eslint-disable-next-line @next/next/no-img-element
    <img
      src={cloudinaryVariant(url, THUMB_TRANSFORM)}
      alt=""
      aria-hidden="true"
      loading="lazy"
      decoding="async"
      className={`h-[54px] w-[72px] flex-none rounded-md border border-border object-cover ${className ?? ""}`}
      onError={() => setFailedUrl(url)}
    />
  );
}
