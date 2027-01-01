"use client";

import { useState } from "react";
import { CLOUDINARY_IMAGE_URL, GALLERY_TRANSFORM, cloudinaryVariant } from "@/schemas/image.schema";

interface IntroImageGalleryProps {
  images?: string[] | null;
  altPrefix: string;
  className?: string;
}

/** Hiển thị lưới ảnh giới thiệu từ Cloudinary; tự bỏ URL không hợp lệ và ẩn ảnh tải lỗi. */
export function IntroImageGallery({ images, altPrefix, className }: IntroImageGalleryProps) {
  const [failed, setFailed] = useState<Set<string>>(() => new Set());
  const list = (images ?? []).filter((u) => CLOUDINARY_IMAGE_URL.test(u));
  const visible = list
    .map((url, index) => ({ url, index }))
    .filter(({ url }) => !failed.has(url));

  if (visible.length === 0) return null;

  return (
    <ul className={`grid grid-cols-2 gap-2 sm:grid-cols-3 ${className ?? ""}`}>
      {visible.map(({ url, index }) => (
        <li key={`${url}-${index}`}>
          <a
            href={url}
            target="_blank"
            rel="noopener noreferrer"
            className="block overflow-hidden rounded-lg border border-border"
          >
            {/* eslint-disable-next-line @next/next/no-img-element */}
            <img
              src={cloudinaryVariant(url, GALLERY_TRANSFORM)}
              alt={`${altPrefix} ${index + 1}`}
              loading="lazy"
              decoding="async"
              className="aspect-[4/3] w-full object-cover"
              onError={() =>
                setFailed((prev) => {
                  if (prev.has(url)) return prev;
                  const next = new Set(prev);
                  next.add(url);
                  return next;
                })
              }
            />
          </a>
        </li>
      ))}
    </ul>
  );
}
