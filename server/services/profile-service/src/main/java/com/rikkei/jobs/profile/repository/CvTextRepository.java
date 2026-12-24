package com.rikkei.jobs.profile.repository;

import com.rikkei.jobs.profile.entity.CvText;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CvTextRepository extends JpaRepository<CvText, CvText.Key> {
    List<CvText> findAllByCvId(UUID cvId);
}
