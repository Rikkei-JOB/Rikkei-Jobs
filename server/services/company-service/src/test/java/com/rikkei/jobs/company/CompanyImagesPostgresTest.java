package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;

import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** DN-01: cột images (jsonb) của companies trên PostgreSQL 16 thật. */
@Testcontainers
class CompanyImagesPostgresTest extends CompanyApiTestSupport {

    private static final String A = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/a.png";
    private static final String B = "https://res.cloudinary.com/demo/image/upload/v1/rikkei-jobs/intro/b.jpg";

    @Container
    static PostgreSQLContainer<?> db = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", db::getJdbcUrl);
        r.add("spring.datasource.username", db::getUsername);
        r.add("spring.datasource.password", db::getPassword);
    }

    @Test
    void dongChenBangSqlThoKhongCoCotImages_docRaMangRong() {
        UUID id = UUID.randomUUID();
        jdbc.update("insert into company.companies (id, name, tax_code, created_by) values (?, ?, ?, ?)",
                id, "Công ty SQL thô", "0300000017", UUID.randomUUID());
        assertThat(companies.findById(id).orElseThrow().getImages()).isEmpty();
        assertThat(jdbc.queryForObject("select images::text from company.companies where id = ?", String.class, id))
                .isEqualTo("[]");
    }

    @Test
    void luuVaDocLaiDungThuTu() {
        Company c = saveCompany("0300000019", CompanyStatus.ACTIVE);
        c.setImages(List.of(B, A));
        companies.save(c);
        assertThat(companies.findById(c.getId()).orElseThrow().getImages()).containsExactly(B, A);
    }
}
