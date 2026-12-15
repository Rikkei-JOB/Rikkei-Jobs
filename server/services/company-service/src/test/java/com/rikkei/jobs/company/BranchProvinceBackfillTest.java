package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/**
 * Kiểm backfill province_code bằng đúng SQL của migration V14: dựng H2 (MODE=PostgreSQL) riêng,
 * migrate tới V13, chèn chi nhánh cũ, rồi migrate tiếp lên V14 và đọc lại.
 */
class BranchProvinceBackfillTest {

    private static final String URL =
        "jdbc:h2:mem:branch_province_backfill;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE";

    private static Flyway flyway(String target) {
        return Flyway.configure()
            .dataSource(URL, "sa", "")
            .schemas("company")
            .defaultSchema("company")
            .locations("classpath:db/migration")
            .target(target)
            .load();
    }

    @Test
    void backfillsProvinceCodeFromCityAndKeepsCity() throws Exception {
        flyway("13").migrate();

        List<String> cities = List.of("Hà Nội", "  đà nẵng ", "TP.HCM", "Thành phố Hồ Chí Minh", "Bình Dương");
        List<UUID> ids = new ArrayList<>();
        try (Connection conn = DriverManager.getConnection(URL, "sa", "")) {
            UUID companyId = UUID.randomUUID();
            try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO company.companies (id, name, tax_code, created_by) VALUES (?, ?, ?, ?)")) {
                ps.setObject(1, companyId);
                ps.setString(2, "Công ty thử backfill");
                ps.setString(3, "0300000001");
                ps.setObject(4, UUID.randomUUID());
                ps.executeUpdate();
            }
            for (int i = 0; i < cities.size(); i++) {
                UUID id = UUID.randomUUID();
                ids.add(id);
                try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO company.company_branch (id, company_id, name, name_lower, city, address, status,"
                        + " created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE',"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)")) {
                    ps.setObject(1, id);
                    ps.setObject(2, companyId);
                    ps.setString(3, "Chi nhánh " + i);
                    ps.setString(4, "chi nhánh " + i);
                    ps.setString(5, cities.get(i));
                    ps.setString(6, "Địa chỉ " + i);
                    ps.executeUpdate();
                }
            }
        }

        flyway("14").migrate();

        List<String> expected = new ArrayList<>();
        expected.add("HA_NOI");
        expected.add("DA_NANG");
        expected.add("HO_CHI_MINH");
        expected.add("HO_CHI_MINH");
        expected.add(null);

        try (Connection conn = DriverManager.getConnection(URL, "sa", "");
             Statement st = conn.createStatement()) {
            for (int i = 0; i < ids.size(); i++) {
                try (ResultSet rs = st.executeQuery(
                    "SELECT city, province_code FROM company.company_branch WHERE id = '" + ids.get(i) + "'")) {
                    assertThat(rs.next()).isTrue();
                    assertThat(rs.getString("city")).isEqualTo(cities.get(i));
                    assertThat(rs.getString("province_code")).isEqualTo(expected.get(i));
                }
            }
        }
    }
}
