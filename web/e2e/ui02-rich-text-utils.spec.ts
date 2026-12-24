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
  test("khoảng trắng đặc biệt đầu chuỗi vẫn nhận HTML (khớp looksLikeHtml backend, tránh lọt XSS)", () => {
    // U+00A0 (nbsp), U+202F, U+FEFF (BOM) nằm trong \s của JS và phải được backend coi là whitespace.
    expect(isRichHtml(" <img src=x onerror=alert(1)>")).toBe(true);
    expect(isRichHtml(" <p>x</p>")).toBe(true);
    expect(isRichHtml("﻿<p>x</p>")).toBe(true);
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
  test("gộp 2+ dòng trống liền nhau thành một (giống backend toPlainText)", () => {
    expect(stripHtml("<p>a</p><p></p><p></p><p>b</p>")).toBe("a\n\nb");
  });
  test("một dòng chỉ chứa &nbsp; giữa hai đoạn vẫn giữ (đếm khớp backend)", () => {
    // Khớp RichTextRules.toPlainText: "a\n \nb" (5 ký tự), KHÔNG rút gọn như trước.
    expect(stripHtml("<p>a</p><p>&nbsp;</p><p>b</p>")).toBe("a\n \nb");
  });
});

test.describe("rich-text: plainTextLength", () => {
  test("đếm theo code point", () => {
    expect(plainTextLength("<p>ab😀</p>")).toBe(3);
    expect(plainTextLength(null)).toBe(0);
    expect(plainTextLength("<p>&nbsp;</p>")).toBe(0);
  });
  test("đếm khớp backend với dòng trống xen giữa", () => {
    // Backend RichTextRules.plainTextLength cho cùng chuỗi này trả 5; web phải trả đúng 5.
    expect(plainTextLength("<p>a</p><p>&nbsp;</p><p>b</p>")).toBe(5);
  });
  test("nbsp (U+00A0) ở đầu/cuối bị cắt, đếm khớp backend (=1)", () => {
    expect(plainTextLength("<p> x </p>")).toBe(1);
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
  test("thực thể số do sanitizer thêm không làm khác bản gốc (tránh dirty oan với C++)", () => {
    expect(normalizeRich("<p>Biết C&#43;&#43;</p>")).toBe(normalizeRich("<p>Biết C++</p>"));
  });
  test("nbsp: &nbsp;, ký tự U+00A0 và dấu cách thường coi như nhau (tránh dirty oan)", () => {
    expect(normalizeRich("<p>a&nbsp;b</p>")).toBe(normalizeRich("<p>a b</p>"));
    expect(normalizeRich("<p>a&nbsp;b</p>")).toBe(normalizeRich("<p>a b</p>"));
  });
  test("<br> và <br /> coi như nhau", () => {
    expect(normalizeRich("<p>a<br>b</p>")).toBe(normalizeRich("<p>a<br />b</p>"));
  });
  test("rel server tự thêm vào link không làm khác bản gốc", () => {
    expect(normalizeRich('<p><a href="https://x">y</a></p>'))
      .toBe(normalizeRich('<p><a href="https://x" rel="noopener noreferrer">y</a></p>'));
  });
});
