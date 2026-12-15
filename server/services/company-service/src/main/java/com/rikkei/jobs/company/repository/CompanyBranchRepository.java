package com.rikkei.jobs.company.repository;

import com.rikkei.jobs.company.entity.BranchStatus;
import com.rikkei.jobs.company.entity.CompanyBranch;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Truy vấn chi nhánh công ty; mọi truy vấn luôn lọc theo company_id để không lộ chi nhánh của công ty khác. */
public interface CompanyBranchRepository extends JpaRepository<CompanyBranch, UUID> {

    /** Danh sách chi nhánh của một công ty: đang hoạt động (ACTIVE) xếp trước, rồi theo tên viết thường tăng dần. */
    List<CompanyBranch> findByCompanyIdOrderByStatusAscNameLowerAsc(UUID companyId);

    /** Danh sách chi nhánh của một công ty theo trạng thái, sắp xếp theo tên viết thường tăng dần. */
    List<CompanyBranch> findByCompanyIdAndStatusOrderByNameLowerAsc(UUID companyId, BranchStatus status);

    /** Lấy một chi nhánh theo id nhưng chỉ khi thuộc đúng công ty (nếu không thì rỗng → 404). */
    Optional<CompanyBranch> findByIdAndCompanyId(UUID id, UUID companyId);

    /** Chi nhánh của công ty theo trạng thái và mã tỉnh/thành (dùng để suy ra nơi làm việc của JD một tỉnh). */
    List<CompanyBranch> findByCompanyIdAndStatusAndProvinceCode(UUID companyId, BranchStatus status, String provinceCode);

    /** Chi nhánh của công ty theo trạng thái và thuộc một trong các mã tỉnh/thành (chọn nơi phỏng vấn theo JD). */
    List<CompanyBranch> findByCompanyIdAndStatusAndProvinceCodeIn(UUID companyId, BranchStatus status,
                                                                  Collection<String> provinceCodes);

    /** Có chi nhánh nào cùng tên viết thường trong công ty chưa (kiểm tra trùng khi tạo). */
    boolean existsByCompanyIdAndNameLower(UUID companyId, String nameLower);

    /** Như trên nhưng bỏ qua chính chi nhánh đang sửa (kiểm tra trùng khi cập nhật). */
    boolean existsByCompanyIdAndNameLowerAndIdNot(UUID companyId, String nameLower, UUID id);

    /** Công ty có chi nhánh nào ở trạng thái này không (dùng cho quy tắc gửi duyệt JD ở M2). */
    boolean existsByCompanyIdAndStatus(UUID companyId, BranchStatus status);

    /** Tên của một chi nhánh theo id (dùng để điền branchName cho JD mà không nạp cả entity). */
    @Query("select b.name from CompanyBranch b where b.id = :id")
    Optional<String> findNameById(@Param("id") UUID id);
}
