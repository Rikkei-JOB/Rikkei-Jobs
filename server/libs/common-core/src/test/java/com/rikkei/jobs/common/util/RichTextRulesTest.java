package com.rikkei.jobs.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RichTextRulesTest {

    @Test
    void doanVanDonDemTheoChu() {
        assertEquals(3, RichTextRules.plainTextLength("<p>abc</p>"));
    }

    @Test
    void thucTheAmpersandDuocGiaiMa() {
        assertEquals("a & b", RichTextRules.toPlainText("<p>a &amp; b</p>"));
        assertEquals(5, RichTextRules.plainTextLength("<p>a &amp; b</p>"));
    }

    @Test
    void nbspChiConKhoangTrangThiBangKhong() {
        assertEquals(0, RichTextRules.plainTextLength("<p>&nbsp;</p>"));
    }

    @Test
    void haiDoanNganCachBangMotDauXuongDong() {
        assertEquals("ab\ncd", RichTextRules.toPlainText("<p>ab</p><p>cd</p>"));
    }

    @Test
    void danhSachMoiMucMotDong() {
        assertEquals("x\ny", RichTextRules.toPlainText("<ul><li>x</li><li>y</li></ul>"));
    }

    @Test
    void thanhBrCungXuongDong() {
        assertEquals("a\nb", RichTextRules.toPlainText("<p>a<br>b</p>"));
        assertEquals("a\nb", RichTextRules.toPlainText("<p>a<br/>b</p>"));
        assertEquals("a\nb", RichTextRules.toPlainText("<p>a<br />b</p>"));
    }

    @Test
    void thucTheKhacDuocGiaiMa() {
        assertEquals("<a> \"b\" 'c' A", RichTextRules.toPlainText("<p>&lt;a&gt; &quot;b&quot; &#39;c&#39; &#65;</p>"));
    }

    @Test
    void thucTheSoNgoaiBmpDemMotCodePoint() {
        // &#128512; là emoji ngoài BMP (2 char, 1 code point)
        assertEquals(1, RichTextRules.plainTextLength("<p>&#128512;</p>"));
    }

    @Test
    void thucTheSoSaiKhongNem() {
        assertEquals("&#99999999999;", RichTextRules.toPlainText("<p>&#99999999999;</p>"));
    }

    @Test
    void gopBaDongTrongTroLen() {
        assertEquals("a\n\nb", RichTextRules.toPlainText("<p>a</p><p></p><p></p><p></p><p>b</p>".replace("<p></p>", "<p>\n</p>")));
    }

    @Test
    void khoangTrangNbspDauCuoiBiCatGiongTrimCuaWeb() {
        // OWASP sanitizer xuất &nbsp; thành ký tự U+00A0 thật; String.strip() không cắt nó, nhưng jsTrim thì có,
        // để đếm độ dài khớp trim() phía web (web = 1 cho cùng chuỗi).
        assertEquals("x", RichTextRules.toPlainText("<p> x </p>"));
        assertEquals(1, RichTextRules.plainTextLength("<p> x </p>"));
    }

    @Test
    void dongTrongXenGiuaGiuNguyenVaDemNamKyTu() {
        // Phải khớp stripHtml/plainTextLength phía web cho cùng chuỗi: "a\n \nb" (5 ký tự).
        assertEquals("a\n \nb", RichTextRules.toPlainText("<p>a</p><p>&nbsp;</p><p>b</p>"));
        assertEquals(5, RichTextRules.plainTextLength("<p>a</p><p>&nbsp;</p><p>b</p>"));
    }

    @Test
    void vanBanThuanTraNguyen() {
        assertEquals("Xin chào\nbạn", RichTextRules.toPlainText("Xin chào\nbạn"));
        assertEquals("abc", RichTextRules.toPlainText("  abc  "));
    }

    @Test
    void nullThanhChuoiRong() {
        assertEquals("", RichTextRules.toPlainText(null));
        assertEquals(0, RichTextRules.plainTextLength(null));
    }

    @Test
    void soSanhKhongPhaiHtml() {
        assertEquals("a < b", RichTextRules.toPlainText("a < b"));
        assertEquals(5, RichTextRules.plainTextLength("a < b"));
    }

    @Test
    void theDayDacVanDemTheoChu() {
        StringBuilder sb = new StringBuilder("<p>");
        for (int i = 0; i < 2000; i++) {
            sb.append("<strong>x</strong>");
        }
        sb.append("</p>");
        assertTrue(sb.length() > RichTextRules.MAX_RAW_LENGTH / 2);
        assertEquals(2000, RichTextRules.plainTextLength(sb.toString()));
        assertTrue(RichTextRules.withinLimits(sb.toString(), 2000));
    }

    @Test
    void bienWithinLimits() {
        assertTrue(RichTextRules.withinLimits("<p>abc</p>", 3));
        assertFalse(RichTextRules.withinLimits("<p>abc</p>", 2));
    }

    @Test
    void nullHoacRongLaHopLe() {
        assertTrue(RichTextRules.withinLimits(null, 0));
        assertTrue(RichTextRules.withinLimits("", 0));
    }

    @Test
    void chuoiThoVuotTranBiTuChoiDuItChu() {
        String raw = "<p>a</p>" + " ".repeat(RichTextRules.MAX_RAW_LENGTH);
        assertTrue(raw.length() > RichTextRules.MAX_RAW_LENGTH);
        assertFalse(RichTextRules.withinLimits(raw, 1_000_000));
    }

    @Test
    void dungBangTranThoVanHopLe() {
        String raw = "<p>a</p>" + " ".repeat(RichTextRules.MAX_RAW_LENGTH - 8);
        assertEquals(RichTextRules.MAX_RAW_LENGTH, raw.length());
        assertTrue(RichTextRules.withinLimits(raw, 10));
    }
}
