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
     * Bảo đảm hàng khoá của người dùng tồn tại. Chạy ở transaction riêng (REQUIRES_NEW) và commit ngay.
     * Lần chạy song song thua cuộc gặp lỗi trùng khoá thì transaction riêng được rollback rồi lỗi bị bỏ qua;
     * bắt lỗi ở ngoài transaction để không dính cờ rollback-only, và transaction chính không bị ảnh hưởng.
     */
    public void ensureLockRow(UUID userId) {
        try {
            requiresNew.executeWithoutResult(status -> lockRepository.saveAndFlush(new SelfAssessmentLock(userId)));
        } catch (DataIntegrityViolationException e) {
            // Hàng khoá đã được luồng khác tạo: đúng mục đích, không cần làm gì thêm.
        }
    }
}
