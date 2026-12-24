package com.rikkei.jobs.common.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HtmlSanitizerTest {

    @Test
    void nullTraVeNull() {
        assertThat(HtmlSanitizer.sanitize(null)).isNull();
    }

    @Test
    void looksLikeHtmlNhanDienDung() {
        assertThat(HtmlSanitizer.looksLikeHtml(null)).isFalse();
        assertThat(HtmlSanitizer.looksLikeHtml("")).isFalse();
        assertThat(HtmlSanitizer.looksLikeHtml("a < b")).isFalse();
        assertThat(HtmlSanitizer.looksLikeHtml("<3")).isFalse();
        assertThat(HtmlSanitizer.looksLikeHtml("<p>x</p>")).isTrue();
        assertThat(HtmlSanitizer.looksLikeHtml("  \n<p>x</p>")).isTrue();
        assertThat(HtmlSanitizer.looksLikeHtml("<!-- x -->")).isTrue();
        assertThat(HtmlSanitizer.looksLikeHtml("</p>")).isTrue();
    }

    @Test
    void khoangTrangDacBietDauChuoiVanNhanHtmlVaLoc() {
        // Character.isWhitespace của Java KHÔNG coi U+00A0/U+202F/U+FEFF là whitespace, nhưng \s của JS thì có.
        // Nếu looksLikeHtml bỏ sót, chuỗi độc dưới đây bị coi là văn bản thuần và lưu nguyên → stored XSS.
        assertThat(HtmlSanitizer.looksLikeHtml(" <img src=x onerror=alert(1)>")).isTrue();
        assertThat(HtmlSanitizer.looksLikeHtml(" <p>x</p>")).isTrue();
        assertThat(HtmlSanitizer.looksLikeHtml("﻿<p>x</p>")).isTrue();
        assertThat(HtmlSanitizer.sanitize(" <img src=x onerror=alert(1)>"))
                .doesNotContain("img").doesNotContain("onerror");
    }

    @Test
    void vanBanThuanTraNguyen() {
        assertThat(HtmlSanitizer.sanitize("Dòng 1\nDòng 2")).isEqualTo("Dòng 1\nDòng 2");
        assertThat(HtmlSanitizer.sanitize("a < b")).isEqualTo("a < b");
    }

    @Test
    void giuTheAnToan() {
        assertThat(HtmlSanitizer.sanitize("<p>a <strong>b</strong> <em>c</em></p>"))
                .contains("<p>", "<strong>b</strong>", "<em>c</em>");
        assertThat(HtmlSanitizer.sanitize("<ul><li>x</li></ul>")).contains("<ul>", "<li>x</li>");
        assertThat(HtmlSanitizer.sanitize("<ol><li>x</li></ol>")).contains("<ol>", "<li>x</li>");
    }

    @Test
    void boScriptKemNoiDung() {
        String out = HtmlSanitizer.sanitize("<script>alert(1)</script><p>ok</p>");
        assertThat(out).doesNotContain("script").doesNotContain("alert").contains("<p>ok</p>");
    }

    @Test
    void boStyleKemNoiDung() {
        String out = HtmlSanitizer.sanitize("<style>p{color:red}</style><p>ok</p>");
        assertThat(out).doesNotContain("style").doesNotContain("color").contains("ok");
    }

    @Test
    void boThuocTinhSuKien() {
        assertThat(HtmlSanitizer.sanitize("<p onclick=\"x()\">a</p>")).doesNotContain("onclick").contains("a");
    }

    @Test
    void boGiaoThucNguyHiem() {
        assertThat(HtmlSanitizer.sanitize("<a href=\"javascript:alert(1)\">x</a>")).doesNotContain("javascript:");
        assertThat(HtmlSanitizer.sanitize("<a href=\"data:text/html,x\">x</a>")).doesNotContain("href");
        assertThat(HtmlSanitizer.sanitize("<a href=\"vbscript:x\">x</a>")).doesNotContain("href");
    }

    @Test
    void lienKetHopLeCoRelVaBoTarget() {
        String out = HtmlSanitizer.sanitize("<a href=\"https://a.vn\" target=\"_blank\">x</a>");
        assertThat(out).contains("href=\"https://a.vn\"").contains("rel=\"noopener noreferrer\"")
                .doesNotContain("target");
    }

    @Test
    void giuMailto() {
        assertThat(HtmlSanitizer.sanitize("<a href=\"mailto:a@b.vn\">x</a>"))
                .contains("href=\"mailto:a&#64;b.vn\"").contains("noopener noreferrer");
    }

    @Test
    void boTheKhongChoPhepNhungGiuChu() {
        assertThat(HtmlSanitizer.sanitize("<p>a</p><img src=x onerror=alert(1)>"))
                .doesNotContain("img").doesNotContain("onerror");
        assertThat(HtmlSanitizer.sanitize("<p>a</p><iframe src=\"http://x.vn\">noidung</iframe>"))
                .doesNotContain("iframe");
        String h1 = HtmlSanitizer.sanitize("<h1>Tieu de</h1>");
        assertThat(h1).doesNotContain("h1").contains("Tieu de");
        String table = HtmlSanitizer.sanitize("<table><tr><td>o</td></tr></table>");
        assertThat(table).doesNotContain("table").doesNotContain("<td").contains("o");
    }

    @Test
    void boComment() {
        assertThat(HtmlSanitizer.sanitize("<p>a</p><!-- x -->")).doesNotContain("<!--").doesNotContain("x -->");
    }

    @Test
    void idempotent() {
        String[] inputs = {
            "<p>a <strong>b</strong></p>",
            "<a href=\"https://a.vn\" target=\"_blank\">x</a>",
            "<script>alert(1)</script><p>ok</p>",
            "<p>a &amp; b &lt; c</p>",
            "<p>a</p><!-- x -->",
            "<ul><li>x</li></ul><h1>t</h1>"
        };
        for (String in : inputs) {
            String once = HtmlSanitizer.sanitize(in);
            assertThat(HtmlSanitizer.sanitize(once)).isEqualTo(once);
        }
    }
}
