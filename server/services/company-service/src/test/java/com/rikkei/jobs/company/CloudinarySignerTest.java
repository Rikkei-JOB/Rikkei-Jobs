package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.company.util.CloudinarySigner;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class CloudinarySignerTest {

    @Test
    void khopViDuTrongTaiLieuCloudinary() {
        Map<String, String> p = new LinkedHashMap<>();
        p.put("timestamp", "1315060510");
        p.put("public_id", "sample_image");
        p.put("eager", "w_400,h_300,c_pad|w_260,h_200,c_crop");
        assertThat(CloudinarySigner.sign(p, "abcd")).isEqualTo("bfd09f95f331f558cbd1320e67aa8d488770583e");
    }

    @Test
    void kyThamSoUploadAnhGioiThieu() {
        assertThat(CloudinarySigner.sign(Map.of("timestamp", "1700000000", "folder", "rikkei-jobs/intro",
                "allowed_formats", "jpg,png"), "test-secret")).isEqualTo("18ea3591dcbc30f411a0f7b2f13ea2acaee30a18");
    }
}
