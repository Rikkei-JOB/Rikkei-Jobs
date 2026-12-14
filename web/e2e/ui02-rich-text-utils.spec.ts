import { test, expect } from "@playwright/test";
import {
  isRichEmpty,
  isRichHtml,
  normalizeRich,
  plainTextLength,
  plainTextToHtml,
  stripHtml,
  toEditorHtml,
} from "../src/lib/rich-text";

test.describe("rich-text: isRichHtml", () => {
  test("nhận biết HTML theo quy tắc của backend", () => {
    expect(isRichHtml("<p>x</p>")).toBe(true);
    expect(isRichHtml("  \n<b>x</b>")).toBe(true);
    expect(isRichHtml("<!-- c -->")).toBe(true);
    expect(isRichHtml("</p>")).toBe(true);
  });
  test("không phải HTML", () => {
    expect(isRichHtml(null)).toBe(false);
    expect(isRichHtml(undefined)).toBe(false);
    expect(isRichHtml("")).toBe(false);
    expect(isRichHtml("a < b")).toBe(false);
    expect(isRichHtml("<3")).toBe(false);
    expect(isRichHtml("<")).toBe(false);
  });
});

test.describe("rich-text: stripHtml", () => {
  test("null, rỗng và văn bản thuần", () => {
    expect(stripHtml(null)).toBe("");
    expect(stripHtml(undefined)).toBe("");
    expect(stripHtml("  a < b  ")).toBe("a < b");
  });
  test("<p>&nbsp;</p> thành rỗng", () => {
    expect(stripHtml("<p>&nbsp;</p>")).toBe("");
  });
  test("hai đoạn thành hai dòng", () => {
    expect(stripHtml("<p>ab</p><p>cd</p>")).toBe("ab\ncd");
  });
  test("li và br thành xuống dòng", () => {
    expect(stripHtml("<ul><li>a</li><li>b</li></ul>")).toBe("a\nb");
    expect(stripHtml("<p>a<br>b<br/>c<br />d</p>")).toBe("a\nb\nc\nd");
  });
  test("giải mã thực thể tên và số", () => {
    expect(stripHtml("<p>&amp; &lt;b&gt; &quot;x&quot; &#39;y&#39;</p>")).toBe(`& <b> "x" 'y'`);
    expect(stripHtml("<p>&#65;&#7843;</p>")).toBe("Aả");
    expect(stripHtml("<p>a&nbsp;b</p>")).toBe("a b");
  });
  test("gộp dòng trống thừa", () => {
    expect(stripHtml("<p>a</p><p></p><p></p><p>b</p>")).toBe("a\nb");
  });
});

test.describe("rich-text: plainTextLength", () => {
  test("đếm theo code point", () => {
    expect(plainTextLength("<p>ab😀</p>")).toBe(3);
    expect(plainTextLength(null)).toBe(0);
    expect(plainTextLength("<p>&nbsp;</p>")).toBe(0);
  });
});

test.describe("rich-text: plainTextToHtml", () => {
  test("văn bản cũ thành đoạn và br", () => {
    expect(plainTextToHtml("A\n\nB\nC")).toBe("<p>A</p><p>B<br>C</p>");
  });
  test("rỗng thành rỗng", () => {
    expect(plainTextToHtml("")).toBe("");
  });
  test("thoát ký tự đặc biệt, không chèn thẻ thật", () => {
    const html = plainTextToHtml("a & <script>alert(1)</script>");
    expect(html).toBe("<p>a &amp; &lt;script&gt;alert(1)&lt;/script&gt;</p>");
    expect(html).not.toContain("<script>");
  });
});

test.describe("rich-text: toEditorHtml", () => {
  test("rỗng, HTML và văn bản thuần", () => {
    expect(toEditorHtml("")).toBe("");
    expect(toEditorHtml(null)).toBe("");
    expect(toEditorHtml("<p>x</p>")).toBe("<p>x</p>");
    expect(toEditorHtml("A\n\nB")).toBe("<p>A</p><p>B</p>");
    expect(toEditorHtml("<b>x")).toBe("<b>x");
    expect(toEditorHtml("a < b")).toBe("<p>a &lt; b</p>");
  });
});

test.describe("rich-text: isRichEmpty", () => {
  test("bắt cả <p>&nbsp;</p>", () => {
    expect(isRichEmpty("<p>&nbsp;</p>")).toBe(true);
    expect(isRichEmpty("<p></p>")).toBe(true);
    expect(isRichEmpty("")).toBe(true);
    expect(isRichEmpty(null)).toBe(true);
    expect(isRichEmpty("<p>a</p>")).toBe(false);
  });
});

test.describe("rich-text: normalizeRich", () => {
  test("văn bản thuần bằng bản bọc <p>", () => {
    expect(normalizeRich("Xin chào")).toBe(normalizeRich("<p>Xin chào</p>"));
  });
  test("rỗng và bỏ khoảng trắng giữa thẻ", () => {
    expect(normalizeRich("<p>&nbsp;</p>")).toBe("");
    expect(normalizeRich(undefined)).toBe("");
    expect(normalizeRich("  <p>a</p>\n  <p>b</p>  ")).toBe("<p>a</p><p>b</p>");
  });
});
