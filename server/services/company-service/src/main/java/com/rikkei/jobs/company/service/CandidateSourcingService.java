package com.rikkei.jobs.company.service;

import com.rikkei.jobs.company.dto.response.CandidateSearchResponse;
import com.rikkei.jobs.company.dto.response.InviteCreatedResponse;
import com.rikkei.jobs.company.dto.response.JobApplicationStatsResponse;
import java.util.List;
import java.util.UUID;

public interface CandidateSourcingService {

    /**
     * Tìm ứng viên công khai hợp với JD, sắp theo điểm khớp giảm dần (NT-16: đọc từ bộ đệm match_scores).
     *
     * @param skillIds rỗng nghĩa là không lọc theo kỹ năng
     * @param query    tìm theo tên hoặc headline, không phân biệt hoa thường và dấu; rỗng nghĩa là không lọc
     */
    CandidateSearchResponse search(UUID hrUserId, UUID jobId, Integer minScore, List<UUID> skillIds, String query,
        int page, int size, String authorization);

    /**
     * NT-08: xuất kết quả tìm kiếm (cùng bộ lọc) ra Excel, tối đa 1.000 dòng đầu theo điểm khớp.
     * Dùng lại đúng các thẻ của {@link #search}, nên không có email hay số điện thoại.
     */
    CandidateExport exportCandidates(UUID hrUserId, UUID jobId, Integer minScore, List<UUID> skillIds, String query,
        String authorization);

    /** File Excel đã tạo: tên file gợi ý và nội dung. {@code truncated}: còn ứng viên sau dòng cuối. */
    record CandidateExport(String fileName, byte[] content, int rows, boolean truncated) {}

    /** Cùng bộ thẻ đầy đủ như tìm kiếm, nhưng nguồn là danh sách quan tâm của JD. */
    CandidateSearchResponse shortlist(UUID hrUserId, UUID jobId, int page, int size, String authorization);

    /**
     * Gửi lời mời. company kiểm những gì nó biết (ứng viên còn công khai, điểm khớp, trạng thái và hạn JD,
     * công ty khoá, độ dài lời nhắn, đã nộp đơn) rồi mới gọi recruitment — nơi quyết định cuối cùng.
     */
    InviteCreatedResponse invite(UUID hrUserId, UUID jobId, UUID candidateId, String message,
        String authorization);

    /** Bảng JD của HR kèm số đơn theo trạng thái. Không thay GET /companies/me/jobs/summary của DN-02. */
    JobApplicationStatsResponse applicationStats(UUID hrUserId, String authorization);
}
