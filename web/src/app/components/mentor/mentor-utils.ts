const ZONE = "Asia/Ho_Chi_Minh";
const DAY = 86_400_000;

/** yyyy-MM-dd theo giờ Việt Nam, dùng để nhóm lịch theo ngày. */
export function dayKey(value: string | Date) {
  return new Intl.DateTimeFormat("en-CA", { timeZone: ZONE, year: "numeric", month: "2-digit", day: "2-digit" }).format(new Date(value));
}

export function formatTime(value: string) {
  return new Intl.DateTimeFormat("vi-VN", { timeZone: ZONE, hour: "2-digit", minute: "2-digit" }).format(new Date(value));
}

/** "Hôm nay", "Ngày mai", "Còn 3 ngày", "2 ngày trước" theo ngày lịch Việt Nam. */
export function relativeDay(value: string, now = Date.now()) {
  const diff = Math.round((Date.parse(`${dayKey(value)}T00:00:00Z`) - Date.parse(`${dayKey(new Date(now))}T00:00:00Z`)) / DAY);
  if (diff === 0) return "Hôm nay";
  if (diff === 1) return "Ngày mai";
  if (diff === -1) return "Hôm qua";
  return diff > 0 ? `Còn ${diff} ngày` : `${-diff} ngày trước`;
}

/** Đã qua ngày đó theo lịch Việt Nam (trong ngày thì chưa tính là quá). */
export const isPastDay = (value: string, now = Date.now()) => dayKey(value) < dayKey(new Date(now));
