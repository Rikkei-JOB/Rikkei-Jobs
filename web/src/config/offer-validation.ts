export function vietnamDate(now: number) {
  return new Intl.DateTimeFormat("en-CA", { timeZone: "Asia/Ho_Chi_Minh", year: "numeric", month: "2-digit", day: "2-digit" }).format(new Date(now));
}

export function vietnamDeadline(value: string) {
  return Date.parse(`${value}+07:00`);
}

export function offerDateError(startDate: string, deadline: number, now: number): string | null {
  if (!/^\d{4}-\d{2}-\d{2}$/.test(startDate) || startDate < vietnamDate(now))
    return "Ngày bắt đầu không được ở quá khứ theo giờ Việt Nam.";
  if (!Number.isFinite(deadline) || deadline <= now) return "Hạn trả lời phải ở tương lai.";
  if (deadline >= Date.parse(`${startDate}T00:00:00+07:00`))
    return "Hạn trả lời phải trước ngày bắt đầu làm việc theo giờ Việt Nam.";
  return null;
}
