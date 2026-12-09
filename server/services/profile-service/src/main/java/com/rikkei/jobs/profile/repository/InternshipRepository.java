package com.rikkei.jobs.profile.repository;
import com.rikkei.jobs.profile.entity.Internship;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
public interface InternshipRepository extends JpaRepository<Internship, UUID> {
    List<Internship> findAllByUserId(UUID userId);
    List<Internship> findAllByUserIdIn(Collection<UUID> userIds);
}
