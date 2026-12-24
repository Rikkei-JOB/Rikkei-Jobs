package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyBranch;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

/** Kiểm thử persistence/migration cho bảng company_branch trên H2 (MODE=PostgreSQL), mẫu JobPersistenceTest. */
class BranchPersistenceTest extends CompanyApiTestSupport {

    private CompanyBranch newBranch(UUID companyId, String name) {
        CompanyBranch branch = new CompanyBranch();
        branch.setCompanyId(companyId);
        branch.setName(name);
        branch.setCity("Hà Nội");
        branch.setAddress("Số 1 đường ABC");
        return branch;
    }

    @Test
    void savesBranchWithDefaults() {
        Company c = saveCompany("0200000001", CompanyStatus.ACTIVE);
        CompanyBranch branch = newBranch(c.getId(), "  Hà Nội  ");

        CompanyBranch saved = companyBranches.saveAndFlush(branch);

        CompanyBranch found = companyBranches.findById(saved.getId()).orElseThrow();
        assertThat(found.getStatus()).isEqualTo(BranchStatus.ACTIVE);
        assertThat(found.getNameLower()).isEqualTo("hà nội");
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void rejectsSameNameInSameCompanyIgnoringCaseAndSpaces() {
        Company c = saveCompany("0200000002", CompanyStatus.ACTIVE);
        companyBranches.saveAndFlush(newBranch(c.getId(), "Đà Nẵng"));

        CompanyBranch duplicate = newBranch(c.getId(), " đà nẵng ");
        assertThatThrownBy(() -> companyBranches.saveAndFlush(duplicate))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void allowsSameNameInDifferentCompanies() {
        Company a = saveCompany("0200000003", CompanyStatus.ACTIVE);
        Company b = saveCompany("0200000004", CompanyStatus.ACTIVE);

        companyBranches.saveAndFlush(newBranch(a.getId(), "Hồ Chí Minh"));
        companyBranches.saveAndFlush(newBranch(b.getId(), "Hồ Chí Minh"));

        assertThat(companyBranches.findByCompanyIdOrderByStatusAscNameLowerAsc(a.getId())).hasSize(1);
        assertThat(companyBranches.findByCompanyIdOrderByStatusAscNameLowerAsc(b.getId())).hasSize(1);
    }

    @Test
    void rejectsUnknownCompany() {
        CompanyBranch orphan = newBranch(UUID.randomUUID(), "Chi nhánh mồ côi");
        assertThatThrownBy(() -> companyBranches.saveAndFlush(orphan))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void listsActiveFirstThenByName() {
        Company c = saveCompany("0200000005", CompanyStatus.ACTIVE);
        Company other = saveCompany("0200000006", CompanyStatus.ACTIVE);

        CompanyBranch b = newBranch(c.getId(), "B");
        b.setStatus(BranchStatus.INACTIVE);
        companyBranches.saveAndFlush(b);
        companyBranches.saveAndFlush(newBranch(c.getId(), "C"));
        CompanyBranch a = companyBranches.saveAndFlush(newBranch(c.getId(), "A"));

        List<CompanyBranch> ordered = companyBranches.findByCompanyIdOrderByStatusAscNameLowerAsc(c.getId());
        assertThat(ordered).extracting(CompanyBranch::getName).containsExactly("A", "C", "B");

        assertThat(companyBranches.findByIdAndCompanyId(a.getId(), other.getId())).isEmpty();
    }

    @Test
    void savesAndReadsProvinceCode() {
        Company c = saveCompany("0200000007", CompanyStatus.ACTIVE);
        CompanyBranch withProvince = newBranch(c.getId(), "Có tỉnh");
        withProvince.setProvinceCode("HA_NOI");
        CompanyBranch withoutProvince = newBranch(c.getId(), "Chưa có tỉnh");

        CompanyBranch savedWith = companyBranches.saveAndFlush(withProvince);
        CompanyBranch savedWithout = companyBranches.saveAndFlush(withoutProvince);

        assertThat(companyBranches.findById(savedWith.getId()).orElseThrow().getProvinceCode()).isEqualTo("HA_NOI");
        // Chi nhánh cũ/chưa chọn tỉnh vẫn lưu được với province_code null.
        assertThat(companyBranches.findById(savedWithout.getId()).orElseThrow().getProvinceCode()).isNull();
    }
}
