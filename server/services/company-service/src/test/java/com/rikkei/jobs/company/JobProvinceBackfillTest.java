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
 * Kiểm backfill job_provinces bằng đúng SQL của migration V15: dựng H2 (MODE=PostgreSQL) riêng,
 * migrate tới V14, chèn JD (có/không chi nhánh, có/không tỉnh), rồi migrate lên V15 và đọc lại.
 * Backfill 1 lấy tỉnh từ chi nhánh; backfill 2 suy tỉnh từ chữ city khi JD chưa có dòng nào.
 */
class JobProvinceBackfillTest {

    private static final String URL =
        "jdbc:h2:mem:job_province_backfill;MODE=PostgreSQL;DB_CLOSE_DELAY=-1;DATABASE_TO_LOWER=TRUE";

    private static Flyway flyway(String target) {
        return Flyway.configure()
            .dataSource(URL, "sa", "")
            .schemas("company")
            .defaultSchema("company")
            .locations("classpath:db/migration")
            .target(target)
            .load();
    }

    /** Lấy danh sách mã tỉnh của một JD, theo thứ tự mã, để so sánh ổn định. */
    private List<String> provinceCodes(Connection conn, UUID jobId) throws Exception {
        List<String> codes = new ArrayList<>();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                 "SELECT province_code FROM company.job_provinces WHERE job_id = '" + jobId
                     + "' ORDER BY province_code")) {
            while (rs.next()) {
                codes.add(rs.getString("province_code"));
            }
        }
        return codes;
    }

    private String cityOf(Connection conn, UUID jobId) throws Exception {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                 "SELECT city FROM company.jobs WHERE id = '" + jobId + "'")) {
            assertThat(rs.next()).isTrue();
            return rs.getString("city");
        }
    }

    @Test
    void backfillsProvincesFromBranchAndCity() throws Exception {
        flyway("14").migrate();

        UUID companyId = UUID.randomUUID();
        UUID branchDaNang = UUID.randomUUID();
        UUID branchNoProvince = UUID.randomUUID();

        // JD sẽ dùng cho các ca: A lấy tỉnh từ chi nhánh; B/C suy từ city; D không khớp; E chi nhánh null → suy từ city.
        UUID jobFromBranch = UUID.randomUUID();      // branch DA_NANG, city null → DA_NANG
        UUID jobHaNoi = UUID.randomUUID();           // city = "  hà nội " → HA_NOI
        UUID jobHcm = UUID.randomUUID();             // city = "TP.HCM" → HO_CHI_MINH
        UUID jobUnknown = UUID.randomUUID();         // city = "Bình Dương" → không có dòng nào
        UUID jobBranchNullCity = UUID.randomUUID();  // chi nhánh tỉnh null + city = "Hà Nội" → HA_NOI (backfill 2)

        try (Connection conn = DriverManager.getConnection(URL, "sa", "")) {
            try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO company.companies (id, name, tax_code, created_by) VALUES (?, ?, ?, ?)")) {
                ps.setObject(1, companyId);
                ps.setString(2, "Công ty thử backfill tỉnh");
                ps.setString(3, "0300000002");
                ps.setObject(4, UUID.randomUUID());
                ps.executeUpdate();
            }

            insertBranch(conn, branchDaNang, companyId, "Chi nhánh Đà Nẵng", "Đà Nẵng", "DA_NANG");
            insertBranch(conn, branchNoProvince, companyId, "Chi nhánh chưa rõ tỉnh", "Nơi nào đó", null);

            insertJob(conn, jobFromBranch, companyId);
            insertJob(conn, jobHaNoi, companyId);
            insertJob(conn, jobHcm, companyId);
            insertJob(conn, jobUnknown, companyId);
            insertJob(conn, jobBranchNullCity, companyId);

            updateJob(conn, jobFromBranch, branchDaNang, null);
            updateJob(conn, jobHaNoi, null, "  hà nội ");
            updateJob(conn, jobHcm, null, "TP.HCM");
            updateJob(conn, jobUnknown, null, "Bình Dương");
            updateJob(conn, jobBranchNullCity, branchNoProvince, "Hà Nội");
        }

        flyway("15").migrate();

        try (Connection conn = DriverManager.getConnection(URL, "sa", "")) {
            assertThat(provinceCodes(conn, jobFromBranch)).containsExactly("DA_NANG");
            assertThat(provinceCodes(conn, jobHaNoi)).containsExactly("HA_NOI");
            assertThat(provinceCodes(conn, jobHcm)).containsExactly("HO_CHI_MINH");
            assertThat(provinceCodes(conn, jobUnknown)).isEmpty();
            assertThat(provinceCodes(conn, jobBranchNullCity)).containsExactly("HA_NOI");

            // city không bị migration thay đổi.
            assertThat(cityOf(conn, jobFromBranch)).isNull();
            assertThat(cityOf(conn, jobHaNoi)).isEqualTo("  hà nội ");
            assertThat(cityOf(conn, jobHcm)).isEqualTo("TP.HCM");
            assertThat(cityOf(conn, jobUnknown)).isEqualTo("Bình Dương");
            assertThat(cityOf(conn, jobBranchNullCity)).isEqualTo("Hà Nội");
        }
    }

    private void insertBranch(Connection conn, UUID id, UUID companyId, String name, String city, String provinceCode)
        throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
            "INSERT INTO company.company_branch (id, company_id, name, name_lower, city, address, status,"
                + " created_at, updated_at, province_code) VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE',"
                + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, ?)")) {
            ps.setObject(1, id);
            ps.setObject(2, companyId);
            ps.setString(3, name);
            ps.setString(4, name.toLowerCase());
            ps.setString(5, city);
            ps.setString(6, "Địa chỉ của " + name);
            ps.setString(7, provinceCode);
            ps.executeUpdate();
        }
    }

    private void insertJob(Connection conn, UUID id, UUID companyId) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
            "INSERT INTO company.jobs (id, company_id, title, created_by) VALUES (?, ?, ?, ?)")) {
            ps.setObject(1, id);
            ps.setObject(2, companyId);
            ps.setString(3, "JD thử backfill");
            ps.setObject(4, UUID.randomUUID());
            ps.executeUpdate();
        }
    }

    private void updateJob(Connection conn, UUID id, UUID branchId, String city) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement(
            "UPDATE company.jobs SET branch_id = ?, city = ? WHERE id = ?")) {
            ps.setObject(1, branchId);
            ps.setString(2, city);
            ps.setObject(3, id);
            ps.executeUpdate();
        }
    }
}
