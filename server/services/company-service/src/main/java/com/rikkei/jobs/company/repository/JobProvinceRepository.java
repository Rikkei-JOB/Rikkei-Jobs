package com.rikkei.jobs.company.repository;

import com.rikkei.jobs.company.entity.JobProvince;
import com.rikkei.jobs.company.entity.JobProvinceId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JobProvinceRepository extends JpaRepository<JobProvince, JobProvinceId> {

    List<JobProvince> findByJobId(UUID jobId);

    List<JobProvince> findByJobIdIn(Collection<UUID> jobIds);

    /**
     * Xoá hàng loạt: flush thay đổi đang chờ trước khi chạy. Không tự clear context (sẽ tách cả Job đang sửa),
     * nên nơi gọi không được nạp JobProvince của JD này trước khi xoá rồi chèn lại cùng khoá.
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from JobProvince p where p.jobId = :jobId")
    void deleteByJobId(@Param("jobId") UUID jobId);
}
