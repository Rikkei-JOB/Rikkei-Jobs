package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.company.util.CloudinaryImages;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CloudinaryImagesTest {
    static final String OK = "https://res.cloudinary.com/demo/image/upload/v1700000000/rikkei-jobs/intro/abc_1.png";

    @Test void nullVaRongLaHopLe() {
        assertThat(CloudinaryImages.firstError(null, "demo")).isEmpty();
        assertThat(CloudinaryImages.firstError(List.of(), "demo")).isEmpty();
        assertThat(CloudinaryImages.firstError(List.of(), "")).isEmpty();
    }
    @Test void nhanUrlCloudinaryDungCloud() {
        assertThat(CloudinaryImages.firstError(List.of(OK,
                "https://res.cloudinary.com/demo/image/upload/c_fill,w_400/x.jpg",
                "https://res.cloudinary.com/demo/image/upload/x.jpeg"), "demo")).isEmpty();
    }
    @Test void quaTamAnh() {
        List<String> nine = IntStream.range(0, 9)
                .mapToObj(i -> "https://res.cloudinary.com/demo/image/upload/a" + i + ".png").toList();
        assertThat(CloudinaryImages.firstError(nine, "demo")).contains("Tối đa 8 ảnh");
    }
    @Test void chuaCauHinhCloud() {
        assertThat(CloudinaryImages.firstError(List.of(OK), " "))
                .contains("Chưa cấu hình dịch vụ lưu ảnh nên chưa nhận được ảnh");
    }
    @Test void phanTuRongHoacQuaDai() {
        assertThat(CloudinaryImages.firstError(Arrays.asList(OK, null), "demo")).contains("Đường dẫn ảnh không được để trống");
        assertThat(CloudinaryImages.firstError(List.of(" "), "demo")).contains("Đường dẫn ảnh không được để trống");
        String longUrl = "https://res.cloudinary.com/demo/image/upload/" + "a".repeat(460) + ".png";
        assertThat(CloudinaryImages.firstError(List.of(longUrl), "demo")).contains("Đường dẫn ảnh tối đa 500 ký tự");
    }
    @ParameterizedTest
    @ValueSource(strings = {
        "http://res.cloudinary.com/demo/image/upload/a.png",
        "https://res.cloudinary.com.evil.com/demo/image/upload/a.png",
        "https://res.cloudinary.com/other/image/upload/a.png",
        "https://res.cloudinary.com/demo2/image/upload/a.png",
        "https://res.cloudinary.com/demo/video/upload/a.png",
        "https://res.cloudinary.com/demo/image/upload/a.gif",
        "https://res.cloudinary.com/demo/image/upload/a.png?x=1",
        "https://res.cloudinary.com/demo/image/upload/a.png#x",
        "https://res.cloudinary.com/demo/image/upload/a b.png",
        "https://res.cloudinary.com/demo/image/upload/a\".png",
        "https://res.cloudinary.com/demo/image/upload/../../other/image/upload/a.png",
        "javascript:alert(1)//.png"
    })
    void tuChoiUrlNgoaiCloud(String url) {
        assertThat(CloudinaryImages.firstError(List.of(url), "demo"))
                .contains("Ảnh phải được tải lên qua chức năng thêm ảnh của hệ thống");
    }
    static final String OTHER = "https://res.cloudinary.com/old/image/upload/v1/rikkei-jobs/intro/cu.png";
    static final String SAI_HOST = "https://evil.com/demo/image/upload/a.png";

    @Test void urlDaLuuThuocCloudKhacVanHopLe() {
        assertThat(CloudinaryImages.firstError(List.of(OTHER, OK), "demo", List.of(OTHER))).isEmpty();
    }
    @Test void urlMoiSaiHostBiChanDuKemUrlDaLuu() {
        assertThat(CloudinaryImages.firstError(List.of(OTHER, SAI_HOST), "demo", List.of(OTHER)))
                .contains("Ảnh phải được tải lên qua chức năng thêm ảnh của hệ thống");
    }
    @Test void chuaCauHinhNhungToanAnhDaLuuThiHopLe() {
        assertThat(CloudinaryImages.firstError(List.of(OK, OTHER), "", List.of(OTHER, OK))).isEmpty();
    }
    @Test void chuaCauHinhMaCoAnhMoiThiBiChan() {
        assertThat(CloudinaryImages.firstError(List.of(OTHER, OK), "", List.of(OTHER)))
                .contains("Chưa cấu hình dịch vụ lưu ảnh nên chưa nhận được ảnh");
    }
    @Test void anhDaLuuVanBiKiemSoLuongVaTrung() {
        List<String> nine = IntStream.range(0, 9)
                .mapToObj(i -> "https://res.cloudinary.com/demo/image/upload/a" + i + ".png").toList();
        assertThat(CloudinaryImages.firstError(nine, "demo", nine)).contains("Tối đa 8 ảnh");
        assertThat(CloudinaryImages.firstError(List.of(OK, OK), "", List.of(OK))).contains("Ảnh bị trùng");
    }
    @Test void existingNullCoiNhuRong() {
        assertThat(CloudinaryImages.firstError(List.of(OK), "demo", null)).isEmpty();
        assertThat(CloudinaryImages.firstError(List.of(SAI_HOST), "demo", null))
                .contains("Ảnh phải được tải lên qua chức năng thêm ảnh của hệ thống");
    }
    @Test void tuChoiAnhTrung() {
        assertThat(CloudinaryImages.firstError(List.of(OK, OK), "demo")).contains("Ảnh bị trùng");
    }
}
