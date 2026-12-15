package com.rikkei.jobs.profile.repository;
import com.rikkei.jobs.profile.entity.Internship;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
public interface InternshipRepository extends JpaRepository<Internship, UUID> {
    List<Internship> findAllByUserId(UUID userId);
    Optional<Internship> findByUserIdAndBatchId(UUID userId,String batchId);
    List<Internship> findAllByUserIdIn(Collection<UUID> userIds);
    @org.springframework.data.jpa.repository.Query("select i from Internship i where lower(trim(i.mentorEmail)) = lower(:email)")
    List<Internship> findAllByMentorEmail(@org.springframework.data.repository.query.Param("email") String email);
}
