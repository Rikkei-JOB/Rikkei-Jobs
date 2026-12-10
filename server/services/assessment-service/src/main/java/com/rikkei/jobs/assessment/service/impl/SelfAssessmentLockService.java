package com.rikkei.jobs.assessment.service.impl;

import com.rikkei.jobs.assessment.entity.SelfAssessmentLock;
import com.rikkei.jobs.assessment.repository.SelfAssessmentLockRepository;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Tạo hàng khoá theo người dùng trong transaction riêng để transaction chính có hàng để khoá. */
@Service
public class SelfAssessmentLockService {

    private final SelfAssessmentLockRepository lockRepository;
    private final TransactionTemplate requiresNew;

    public SelfAssessmentLockService(
            @Lazy SelfAssessmentLockRepository lockRepository, @Lazy PlatformTransactionManager transactionManager) {
        this.lockRepository = lockRepository;
        this.requiresNew = new TransactionTemplate(transactionManager);
        this.requiresNew.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * Bảo đảm hàng khoá của người dùng tồn tại. Hàng này chỉ cần tạo một lần cho mỗi người dùng (ở lần
     * gửi đầu tiên), nên trước hết đọc {@code existsById} ngay trong transaction đang chạy: đã có thì
     * trả về luôn, không mở transaction riêng và không chèn — những lần gửi sau (phần lớn) chỉ dùng một
     * connection và không ghi dòng ERROR trùng khoá vào log Postgres.
     * <p>Chỉ khi chưa có hàng mới chèn trong transaction riêng (REQUIRES_NEW) rồi commit ngay. Hai lần
     * gửi đầu tiên song song: luồng thua cuộc gặp lỗi trùng khoá, bắt ở ngoài transaction để không dính
     * cờ rollback-only và transaction chính không bị ảnh hưởng.
     */
    public void ensureLockRow(UUID userId) {
        if (lockRepository.existsById(userId)) {
            return;
        }
        try {
            requiresNew.executeWithoutResult(status -> lockRepository.saveAndFlush(new SelfAssessmentLock(userId)));
        } catch (DataIntegrityViolationException e) {
            // Hàng khoá đã được luồng khác tạo: đúng mục đích, không cần làm gì thêm.
        }
    }
}
