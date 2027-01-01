package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.company.config.AppProperties;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.dto.response.CloudinarySignResponse;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.service.CompanyService;
import com.rikkei.jobs.company.service.impl.CloudinarySignatureServiceImpl;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;

class CloudinarySignatureServiceImplTest {

    private static final UUID HR = UUID.randomUUID();

    private AppProperties props;
    private CompanyService companyService;
    private CloudinarySignatureServiceImpl service;

    @BeforeEach
    void setUp() {
        props = new AppProperties();
        props.getCloudinary().setCloudName("demo");
        props.getCloudinary().setApiKey("123456");
        props.getCloudinary().setApiSecret("test-secret");
        props.getCloudinary().setUploadFolder("rikkei-jobs/intro");
        Clock clock = Clock.fixed(Instant.ofEpochSecond(1_700_000_000L), ZoneOffset.UTC);
        companyService = Mockito.mock(CompanyService.class);
        service = new CloudinarySignatureServiceImpl(companyService, props, clock);
    }

    private static Company company(CompanyStatus status) {
        Company company = new Company();
        company.setStatus(status);
        return company;
    }

    @Test
    void kyChoHrCoCongTyHoatDong() {
        when(companyService.findMine(HR)).thenReturn(company(CompanyStatus.ACTIVE));

        CloudinarySignResponse r = service.signUpload(HR);

        assertThat(r).isEqualTo(new CloudinarySignResponse("demo", "123456", 1_700_000_000L,
                "18ea3591dcbc30f411a0f7b2f13ea2acaee30a18", "rikkei-jobs/intro", "jpg,png"));
    }

    @Test
    void congTyBiKhoa() {
        when(companyService.findMine(HR)).thenReturn(company(CompanyStatus.LOCKED));

        assertThatThrownBy(() -> service.signUpload(HR)).isInstanceOf(CompanyException.class)
                .extracting("code").isEqualTo(CompanyErrorCode.COMPANY_LOCKED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cloudName", "apiKey", "apiSecret"})
    void thieuCauHinh(String field) {
        when(companyService.findMine(HR)).thenReturn(company(CompanyStatus.ACTIVE));
        switch (field) {
            case "cloudName" -> props.getCloudinary().setCloudName(" ");
            case "apiKey" -> props.getCloudinary().setApiKey(" ");
            case "apiSecret" -> props.getCloudinary().setApiSecret(" ");
            default -> throw new IllegalArgumentException(field);
        }

        assertThatThrownBy(() -> service.signUpload(HR)).isInstanceOf(CompanyException.class)
                .extracting("code").isEqualTo(CompanyErrorCode.IMAGE_UPLOAD_NOT_CONFIGURED);
    }

    @Test
    void hrChuaGanCongTy() {
        when(companyService.findMine(HR)).thenThrow(new ResourceNotFoundException("Không tìm thấy công ty"));

        assertThatThrownBy(() -> service.signUpload(HR)).isInstanceOf(ResourceNotFoundException.class);
    }
}
