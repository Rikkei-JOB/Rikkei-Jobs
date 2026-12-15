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

/**
 * Chuyển HTML thành văn bản thuần (giữ xuống dòng giữa các đoạn); văn bản thuần chỉ `trim()`.
 * Phải khớp thuật toán RichTextRules.toPlainText ở backend để đếm độ dài hai phía bằng nhau:
 * KHÔNG trim từng dòng, KHÔNG bỏ hết dòng trống, chỉ gộp 2+ dòng trống liền nhau thành một.
 */
export function stripHtml(value: Maybe): string {
  if (value == null) return "";
  if (!isRichHtml(value)) return value.trim();
  const noTags = value
    .replace(/<\/p\s*>/gi, "\n")
    .replace(/<\/li\s*>/gi, "\n")
    .replace(/<br\s*\/?>/gi, "\n")
    .replace(/<[^>]*>/g, "");
  return decodeEntities(noTags).replace(/\n(?:[ \t]*\n){2,}/g, "\n\n").trim();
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

/**
 * Chuẩn hoá để so sánh "có sửa không". Phải khớp giữa chuỗi trong editor (CKEditor) và chuỗi đã lọc
 * mà server trả về, nếu không form sẽ "dirty oan" rồi đòi lý do chỉnh sửa. OWASP sanitizer mã hoá một số
 * ký tự (ví dụ "+" thành "&#43;") và luôn thêm rel vào link, nên ở đây giải mã thực thể, chuẩn hoá `<br>`
 * và bỏ rel trước khi so; cuối cùng bỏ khoảng trắng giữa các thẻ.
 */
export function normalizeRich(value: Maybe): string {
  if (!value || isRichEmpty(value)) return "";
  return decodeEntities(toEditorHtml(value))
    // CKEditor xuất &nbsp; (decodeEntities đổi thành dấu cách thường) còn OWASP sanitizer đổi thành ký tự
    // U+00A0 thật; đưa cả hai về dấu cách thường để không "dirty oan" khi gõ nbsp hoặc dấu cách cuối câu.
    .replace(/ /g, " ")
    .replace(/<br\s*\/?>/gi, "<br>")
    .replace(/\s+rel="[^"]*"/gi, "")
    .replace(/>\s+</g, "><")
    .trim();
}
