package com.rikkei.jobs.company;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.rikkei.jobs.common.config.exception.ConflictException;
import com.rikkei.jobs.common.config.exception.ResourceNotFoundException;
import com.rikkei.jobs.company.config.exception.CompanyErrorCode;
import com.rikkei.jobs.company.config.exception.CompanyException;
import com.rikkei.jobs.company.dto.request.BranchRequest;
import com.rikkei.jobs.company.dto.response.BranchResponse;
import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.Company;
import com.rikkei.jobs.company.entity.CompanyBranch;
import com.rikkei.jobs.company.entity.CompanyStatus;
import com.rikkei.jobs.company.service.BranchService;
import com.rikkei.jobs.company.support.CompanyApiTestSupport;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Kiểm thử nghiệp vụ quản lý chi nhánh công ty ở tầng service (bao gồm nhánh phòng thủ COMPANY_LOCKED). */
class BranchServiceTest extends CompanyApiTestSupport {

    @Autowired
    private BranchService branchService;

    private static BranchRequest request(String name, String provinceCode, String address) {
        BranchRequest req = new BranchRequest();
        req.setName(name);
        req.setProvinceCode(provinceCode);
        req.setAddress(address);
        return req;
    }

    @Test
    void createStripsAndPersistsActive() {
        Company company = saveCompany("0300000001", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());

        BranchResponse created = branchService.create(HR1, request("  Hà Nội ", "HA_NOI", " 1 Phố X "));

        assertThat(created.name()).isEqualTo("Hà Nội");
        assertThat(created.provinceCode()).isEqualTo("HA_NOI");
        assertThat(created.city()).isEqualTo("Hà Nội");
        assertThat(created.address()).isEqualTo("1 Phố X");
        assertThat(created.status()).isEqualTo(BranchStatus.ACTIVE);

        CompanyBranch saved = companyBranches.findById(created.id()).orElseThrow();
        assertThat(saved.getCompanyId()).isEqualTo(company.getId());
        assertThat(saved.getName()).isEqualTo("Hà Nội");
        assertThat(saved.getProvinceCode()).isEqualTo("HA_NOI");
        assertThat(saved.getCity()).isEqualTo("Hà Nội");
        assertThat(saved.getAddress()).isEqualTo("1 Phố X");
        assertThat(saved.getStatus()).isEqualTo(BranchStatus.ACTIVE);
    }

    @Test
    void duplicateNameIsConflictIgnoringCaseAndSpaces() {
        Company companyA = saveCompany("0300000002", CompanyStatus.ACTIVE);
        Company companyB = saveCompany("0300000003", CompanyStatus.ACTIVE);
        linkHr(HR1, companyA.getId());
        linkHr(HR2, companyB.getId());

        branchService.create(HR1, request("Đà Nẵng", "DA_NANG", "1 Trần Phú"));

        assertThatThrownBy(() -> branchService.create(HR1, request(" đà nẵng ", "DA_NANG", "2 Bạch Đằng")))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Tên chi nhánh đã tồn tại");

        BranchResponse otherCompany = branchService.create(HR2, request(" đà nẵng ", "DA_NANG", "3 Lê Duẩn"));
        assertThat(otherCompany.name()).isEqualTo("đà nẵng");
        assertThat(otherCompany.status()).isEqualTo(BranchStatus.ACTIVE);
    }

    @Test
    void updateKeepingOwnNameIsAllowed() {
        Company company = saveCompany("0300000004", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());

        BranchResponse hanoi = branchService.create(HR1, request("Hà Nội", "HA_NOI", "Địa chỉ cũ"));
        branchService.create(HR1, request("Hồ Chí Minh", "HO_CHI_MINH", "1 Nguyễn Huệ"));

        BranchResponse updated = branchService.update(HR1, hanoi.id(), request("  hà nội ", "HA_NOI", " Địa chỉ mới "));
        assertThat(updated.name()).isEqualTo("hà nội");
        assertThat(updated.address()).isEqualTo("Địa chỉ mới");

        assertThatThrownBy(() -> branchService.update(HR1, hanoi.id(), request(" hồ chí minh ", "HA_NOI", "Số 2")))
                .isInstanceOf(ConflictException.class)
                .hasMessage("Tên chi nhánh đã tồn tại");
    }

    @Test
    void otherCompanyBranchIsNotFound() {
        Company companyA = saveCompany("0300000005", CompanyStatus.ACTIVE);
        Company companyB = saveCompany("0300000006", CompanyStatus.ACTIVE);
        linkHr(HR1, companyA.getId());
        linkHr(HR2, companyB.getId());

        BranchResponse branchB = branchService.create(HR2, request("Chi nhánh B", "DA_NANG", "Số 10"));

        assertThatThrownBy(() -> branchService.update(HR1, branchB.id(), request("Đổi lén", "HA_NOI", "Số 99")))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Không tìm thấy chi nhánh");

        assertThatThrownBy(() -> branchService.changeStatus(HR1, branchB.id(), BranchStatus.INACTIVE))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Không tìm thấy chi nhánh");

        CompanyBranch unchanged = companyBranches.findById(branchB.id()).orElseThrow();
        assertThat(unchanged.getName()).isEqualTo("Chi nhánh B");
        assertThat(unchanged.getCity()).isEqualTo("Đà Nẵng");
        assertThat(unchanged.getAddress()).isEqualTo("Số 10");
        assertThat(unchanged.getStatus()).isEqualTo(BranchStatus.ACTIVE);
    }

    @Test
    void hrWithoutCompanyIsNotFound() {
        assertThatThrownBy(() -> branchService.list(UUID.randomUUID(), null))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Không tìm thấy công ty");
    }

    @Test
    void lockedCompanyCannotWriteButCanRead() {
        Company company = saveCompany("0300000007", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());
        BranchResponse existing = branchService.create(HR1, request("Hà Nội", "HA_NOI", "Số 1"));

        company.setStatus(CompanyStatus.LOCKED);
        companies.saveAndFlush(company);

        assertThatThrownBy(() -> branchService.create(HR1, request("Đà Nẵng", "DA_NANG", "Số 2")))
                .isInstanceOfSatisfying(CompanyException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(CompanyErrorCode.COMPANY_LOCKED));

        assertThatThrownBy(() -> branchService.update(HR1, existing.id(), request("Tên mới", "HA_NOI", "Số 3")))
                .isInstanceOfSatisfying(CompanyException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(CompanyErrorCode.COMPANY_LOCKED));

        assertThatThrownBy(() -> branchService.changeStatus(HR1, existing.id(), BranchStatus.INACTIVE))
                .isInstanceOfSatisfying(CompanyException.class,
                        ex -> assertThat(ex.getCode()).isEqualTo(CompanyErrorCode.COMPANY_LOCKED));

        List<BranchResponse> branches = branchService.list(HR1, null);
        assertThat(branches).extracting(BranchResponse::id).containsExactly(existing.id());
    }

    @Test
    void listOrdersActiveFirstAndFiltersByStatus() {
        Company company = saveCompany("0300000008", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());

        BranchResponse b = branchService.create(HR1, request("B", "HA_NOI", "Số 2"));
        branchService.changeStatus(HR1, b.id(), BranchStatus.INACTIVE);
        branchService.create(HR1, request("C", "HA_NOI", "Số 3"));
        branchService.create(HR1, request("A", "HA_NOI", "Số 1"));

        assertThat(branchService.list(HR1, null))
                .extracting(BranchResponse::name)
                .containsExactly("A", "C", "B");

        assertThat(branchService.list(HR1, BranchStatus.INACTIVE))
                .extracting(BranchResponse::name)
                .containsExactly("B");
    }

    @Test
    void changeStatusToSameValueIsNoop() throws InterruptedException {
        Company company = saveCompany("0300000009", CompanyStatus.ACTIVE);
        linkHr(HR1, company.getId());

        BranchResponse created = branchService.create(HR1, request("Hà Nội", "HA_NOI", "Số 1"));
        Instant oldUpdatedAt = companyBranches.findById(created.id()).orElseThrow().getUpdatedAt();
        Thread.sleep(5);

        BranchResponse noop = branchService.changeStatus(HR1, created.id(), BranchStatus.ACTIVE);
        assertThat(noop.status()).isEqualTo(BranchStatus.ACTIVE);
        assertThat(noop.updatedAt()).isEqualTo(oldUpdatedAt);

        BranchResponse inactivated = branchService.changeStatus(HR1, created.id(), BranchStatus.INACTIVE);
        assertThat(inactivated.status()).isEqualTo(BranchStatus.INACTIVE);

        BranchResponse reopened = branchService.changeStatus(HR1, created.id(), BranchStatus.ACTIVE);
        assertThat(reopened.status()).isEqualTo(BranchStatus.ACTIVE);
    }
}
