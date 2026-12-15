package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.entity.InterviewRound;
import com.rikkei.jobs.recruitment.entity.InterviewRoundResult;
import com.rikkei.jobs.recruitment.entity.InterviewRoundRevision;
import com.rikkei.jobs.recruitment.repository.InterviewRoundRepository;
import com.rikkei.jobs.recruitment.repository.InterviewRoundRevisionRepository;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Ghi chú HTML của mentor (rich text UI-02) có thể dài tới 50.000 ký tự, nên cả
 * {@code interview_rounds.note} lẫn {@code interview_round_revisions.old_note/new_note}
 * phải chứa được đúng 50.000 ký tự và đọc lại nguyên vẹn.
 */
class InterviewRoundNotePersistenceTest extends ApplicationIntegrationSupport {
    @Autowired InterviewRoundRepository rounds;
    @Autowired InterviewRoundRevisionRepository revisions;

    @Test void luuDuocGhiChuDai50NghinKyTu() throws Exception {
        UUID applicationId = apply();
        String ghiChuDai = "a".repeat(50_000);

        // Vòng phỏng vấn với ghi chú dài.
        InterviewRound round = new InterviewRound();
        round.setId(UUID.randomUUID());
        round.setApplicationId(applicationId);
        round.setRoundNo(1);
        round.setName("Phỏng vấn kỹ thuật");
        round.setInterviewerEmail("hr@test.local");
        round.setResult(InterviewRoundResult.PENDING);
        round.setNote(ghiChuDai);
        round.setCreatedAt(NOW);
        rounds.saveAndFlush(round);

        // Bản ghi lịch sử chỉnh sửa với ghi chú cũ và mới đều dài.
        InterviewRoundRevision revision = new InterviewRoundRevision();
        revision.setId(UUID.randomUUID());
        revision.setRoundId(round.getId());
        revision.setApplicationId(applicationId);
        revision.setActorId(user);
        revision.setOldResult(InterviewRoundResult.PENDING);
        revision.setNewResult(InterviewRoundResult.PASS);
        revision.setOldNote(ghiChuDai);
        revision.setNewNote(ghiChuDai);
        revision.setCreatedAt(NOW);
        revisions.saveAndFlush(revision);

        // Đọc lại từ DB và so khớp nguyên vẹn.
        InterviewRound docLai = rounds.findById(round.getId()).orElseThrow();
        assertEquals(50_000, docLai.getNote().length());
        assertEquals(ghiChuDai, docLai.getNote());

        InterviewRoundRevision revisionDocLai = revisions.findById(revision.getId()).orElseThrow();
        assertEquals(ghiChuDai, revisionDocLai.getOldNote());
        assertEquals(ghiChuDai, revisionDocLai.getNewNote());
    }
}
