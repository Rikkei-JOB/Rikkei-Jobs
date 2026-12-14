/**
 * Hàm thuần xử lý rich text (HTML) dùng chung cho editor, màn xem và xem trước.
 * Không import thư viện, không dùng window/document nên chạy được cả server lẫn Node.
 * Quy tắc isRichHtml/stripHtml phải khớp HtmlSanitizer.looksLikeHtml và
 * RichTextRules.toPlainText ở backend.
 */

/** Giá trị rỗng (null/undefined) coi như chuỗi rỗng. */
type Maybe = string | null | undefined;

/** Giống looksLikeHtml ở backend: bỏ khoảng trắng đầu, bắt đầu bằng `<` rồi chữ cái, `!` hoặc `/`. */
export function isRichHtml(value: Maybe): boolean {
  if (!value) return false;
  return /^\s*<[A-Za-z!/]/.test(value);
}

const NAMED_ENTITIES: Record<string, string> = {
  nbsp: " ",
  amp: "&",
  lt: "<",
  gt: ">",
  quot: '"',
};

/** Giải mã thực thể tên thường gặp và thực thể số `&#NNN;` trong một lượt (tránh giải mã hai lần). */
function decodeEntities(text: string): string {
  return text.replace(/&(?:#(\d+)|(nbsp|amp|lt|gt|quot));/g, (match, num?: string, name?: string) => {
    if (name) return NAMED_ENTITIES[name];
    const code = Number(num);
    return Number.isInteger(code) && code >= 0 && code <= 0x10ffff ? String.fromCodePoint(code) : match;
  });
}

/** Chuyển HTML thành văn bản thuần (giữ xuống dòng giữa các đoạn); văn bản thuần chỉ `trim()`. */
export function stripHtml(value: Maybe): string {
  if (value == null) return "";
  if (!isRichHtml(value)) return value.trim();
  const withBreaks = value
    .replace(/<\/p\s*>/gi, "\n")
    .replace(/<\/li\s*>/gi, "\n")
    .replace(/<br\s*\/?>/gi, "\n");
  const noTags = withBreaks.replace(/<[^>]*>/g, "");
  return decodeEntities(noTags)
    .split("\n")
    .map((line) => line.trim())
    .filter((line) => line !== "")
    .join("\n")
    .trim();
}

/** Số ký tự (theo code point) của văn bản thuần sau khi bỏ thẻ. */
export function plainTextLength(value: Maybe): number {
  return [...stripHtml(value)].length;
}

function escapeHtml(text: string): string {
  return text.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
}

/** Văn bản thuần cũ thành HTML cho editor: dòng trống tách `<p>`, xuống dòng đơn thành `<br>`. */
export function plainTextToHtml(text: Maybe): string {
  if (!text || text.trim() === "") return "";
  return text
    .replace(/\r\n?/g, "\n")
    .trim()
    .split(/\n{2,}/)
    .map((para) => `<p>${escapeHtml(para).replace(/\n/g, "<br>")}</p>`)
    .join("");
}

/** Giá trị nạp vào editor: rỗng thì "", đã là HTML thì giữ nguyên, ngược lại đổi từ văn bản thuần. */
export function toEditorHtml(value: Maybe): string {
  if (!value) return "";
  return isRichHtml(value) ? value : plainTextToHtml(value);
}

/** Rỗng về mặt nội dung (bắt cả `<p>&nbsp;</p>`). */
export function isRichEmpty(value: Maybe): boolean {
  return stripHtml(value) === "";
}

/** Chuẩn hoá để so sánh "có sửa không": rỗng thì "", ngược lại HTML bỏ khoảng trắng giữa các thẻ. */
export function normalizeRich(value: Maybe): string {
  if (!value || isRichEmpty(value)) return "";
  return toEditorHtml(value).replace(/>\s+</g, "><").trim();
}
