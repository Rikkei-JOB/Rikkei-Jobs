package com.rikkei.jobs.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class PiiMaskerTest {

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', textBlock = """
            a@b.com, 0912345678                              | [EMAIL], [PHONE]
            Liên hệ nguyen.van.an+cv@rikkei.edu.vn nhé       | Liên hệ [EMAIL] nhé
            SĐT: 0912 345 678                                 | SĐT: [PHONE]
            SĐT: 0912.345.678 hoặc 0987-654-321               | SĐT: [PHONE] hoặc [PHONE]
            Gọi +84912345678                                  | Gọi [PHONE]
            Gọi +84 912 345 678 giờ hành chính                | Gọi [PHONE] giờ hành chính
            Số 84912345678                                    | Số [PHONE]
            Bàn: 02438123456                                  | Bàn: [PHONE]
            CCCD 001203004567                                 | CCCD [ID]
            CCCD:079099001234, email AN@GMAIL.COM             | CCCD:[ID], email [EMAIL]
            0912345678@gmail.com                              | [EMAIL]
            Tôi tên An, sđt 0356789012, cccd 038201000111.    | Tôi tên An, sđt [PHONE], cccd [ID].
            """)
    void masksPersonalData(String input, String expected) {
        assertThat(PiiMasker.mask(input)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', textBlock = """
            Điểm khớp: 78/100. Java 82/80 (bắt buộc); SQL 81/90
            Lương 15000000 VND, hoặc 15.000.000 đồng
            Mã JD 2026120300 và năm 2026
            Số 1234567890123 có 13 chữ số
            Số 0012345678 bắt đầu 00 không phải số điện thoại
            Email chưa đủ: an@localhost
            """)
    void leavesOrdinaryTextUntouched(String input) {
        assertThat(PiiMasker.mask(input)).isEqualTo(input);
    }

    @org.junit.jupiter.api.Test
    void nullAndEmptyPassThrough() {
        assertThat(PiiMasker.mask(null)).isNull();
        assertThat(PiiMasker.mask("")).isEmpty();
    }
}
