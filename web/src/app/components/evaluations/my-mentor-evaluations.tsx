"use client";

import { useAuthStore } from "@/hooks/use-auth-store";
import { MentorEvaluations } from "@/app/components/evaluations/mentor-evaluations";

/**
 * Khối "Đánh giá từ mentor" trên trang "Hồ sơ của tôi" của ứng viên.
 *
 * <p>Trang {@code /candidate/profile} là server component; wrapper client này lấy id của chính
 * ứng viên từ store xác thực rồi gọi lại {@link MentorEvaluations} (xem theo chính chủ, luôn được phép).
 * Chờ store hydrate xong mới có id nên lần render đầu có thể rỗng, sau đó hiện khối.
 */
export function MyMentorEvaluations() {
  const userId = useAuthStore((state) => state.user?.id);
  if (!userId) return null;
  return <MentorEvaluations userId={userId} />;
}
