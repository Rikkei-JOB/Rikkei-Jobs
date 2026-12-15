package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.rikkei.jobs.company.dto.response.ProvinceResponse;
import com.rikkei.jobs.company.service.impl.ProvinceServiceImpl;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ProvinceServiceTest {

    private final ProvinceServiceImpl service = new ProvinceServiceImpl(new ObjectMapper());

    @Test
    void loadsExactly34ProvincesWithUniqueCodes() {
        List<ProvinceResponse> items = service.list();
        assertThat(items).hasSize(34);
        assertThat(new HashSet<>(items.stream().map(ProvinceResponse::code).toList())).hasSize(34);
        assertThat(items.get(0).code()).isEqualTo("HA_NOI");
        assertThat(items.get(0).name()).isEqualTo("Hà Nội");
    }

    @Test
    void existsAndNameOf() {
        assertThat(service.exists("DA_NANG")).isTrue();
        assertThat(service.exists("da_nang")).isFalse();
        assertThat(service.exists(null)).isFalse();
        assertThat(service.nameOf("HO_CHI_MINH")).isEqualTo(Optional.of("Hồ Chí Minh"));
        assertThat(service.nameOf("XXX")).isEmpty();
        assertThat(service.nameOf(null)).isEmpty();
    }

    @Test
    void resolveKeepsCatalogOrderAndSkipsUnknownAndDuplicates() {
        assertThat(service.resolve(List.of("DA_NANG", "XXX", "HA_NOI", "DA_NANG", "ha_noi")))
            .extracting(ProvinceResponse::code).containsExactly("HA_NOI", "DA_NANG");
        assertThat(service.resolve(List.of())).isEmpty();
        assertThat(service.resolve(null)).isEmpty();
    }

    @Test
    void validateRejectsDuplicateBlankAndBadCode() {
        assertThatThrownBy(() -> ProvinceServiceImpl.validate(List.of(
                new ProvinceResponse("HA_NOI", "Hà Nội"), new ProvinceResponse("HA_NOI", "Hà Nội 2"))))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> ProvinceServiceImpl.validate(List.of(new ProvinceResponse("HA_NOI", " "))))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> ProvinceServiceImpl.validate(List.of(new ProvinceResponse("ha noi", "Hà Nội"))))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> ProvinceServiceImpl.validate(List.of()))
            .isInstanceOf(IllegalStateException.class);
    }
}
