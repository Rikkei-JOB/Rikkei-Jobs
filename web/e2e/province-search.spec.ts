import { test, expect } from "@playwright/test";
import { filterByQuery, normalizeVietnamese } from "../src/helper/vietnamese-search";

const provinces = ["Đà Nẵng", "Đắk Lắk", "Hà Nội", "Hồ Chí Minh"];
const text = (item: string) => item;

test.describe("tìm kiếm tiếng Việt không dấu", () => {
  test("normalizeVietnamese bỏ dấu, đổi đ thành d", () => {
    expect(normalizeVietnamese("Đà Nẵng")).toBe("da nang");
    expect(normalizeVietnamese("ĐẮK LẮK")).toBe("dak lak");
  });

  test("normalizeVietnamese gộp khoảng trắng và cắt hai đầu", () => {
    expect(normalizeVietnamese("  Hồ   Chí Minh ")).toBe("ho chi minh");
  });

  test("filterByQuery lọc không phân biệt dấu/hoa thường", () => {
    expect(filterByQuery(provinces, "da", text)).toEqual(["Đà Nẵng", "Đắk Lắk"]);
    expect(filterByQuery(provinces, "HA NOI", text)).toEqual(["Hà Nội"]);
  });

  test("filterByQuery trả toàn bộ khi truy vấn rỗng, rỗng khi không khớp", () => {
    expect(filterByQuery(provinces, "  ", text)).toEqual(provinces);
    expect(filterByQuery(provinces, "xyz", text)).toEqual([]);
  });
});
