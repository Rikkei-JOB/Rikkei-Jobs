/** Chuẩn hoá chuỗi để so khớp: chữ thường, bỏ dấu, đ thành d, gộp khoảng trắng. */
export function normalizeVietnamese(text: string): string {
  return text
    .toLowerCase()
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .replace(/đ/g, "d")
    .replace(/\s+/g, " ")
    .trim();
}

/** Lọc danh sách theo truy vấn không phân biệt dấu/hoa thường, giữ nguyên thứ tự. */
export function filterByQuery<T>(
  items: readonly T[],
  query: string,
  getText: (item: T) => string,
): T[] {
  const needle = normalizeVietnamese(query);
  if (!needle) return [...items];
  return items.filter((item) => normalizeVietnamese(getText(item)).includes(needle));
}
