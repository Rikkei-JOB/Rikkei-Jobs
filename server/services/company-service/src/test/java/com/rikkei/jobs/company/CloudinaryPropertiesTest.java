package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.company.config.AppProperties;
import org.junit.jupiter.api.Test;

/** Cấu hình Cloudinary được cắt khoảng trắng ngay khi gán. */
class CloudinaryPropertiesTest {

    @Test
    void catKhoangTrangKhiGan() {
        AppProperties.Cloudinary cloudinary = new AppProperties.Cloudinary();
        cloudinary.setCloudName("  demo ");
        cloudinary.setApiKey(" 123\t");
        cloudinary.setApiSecret(" s3cr3t\n");
        cloudinary.setUploadFolder(" nhom/anh ");

        assertThat(cloudinary.getCloudName()).isEqualTo("demo");
        assertThat(cloudinary.getApiKey()).isEqualTo("123");
        assertThat(cloudinary.getApiSecret()).isEqualTo("s3cr3t");
        assertThat(cloudinary.getUploadFolder()).isEqualTo("nhom/anh");
        assertThat(cloudinary.isConfigured()).isTrue();
    }

    @Test
    void chiCoKhoangTrangHoacNullThiCoiNhuChuaCauHinh() {
        AppProperties.Cloudinary cloudinary = new AppProperties.Cloudinary();
        cloudinary.setCloudName("   ");
        cloudinary.setApiKey(null);
        cloudinary.setApiSecret("x");
        cloudinary.setUploadFolder("  ");

        assertThat(cloudinary.getCloudName()).isEmpty();
        assertThat(cloudinary.getApiKey()).isEmpty();
        assertThat(cloudinary.getUploadFolder()).isEqualTo("rikkei-jobs/intro");
        assertThat(cloudinary.isConfigured()).isFalse();
    }
}
