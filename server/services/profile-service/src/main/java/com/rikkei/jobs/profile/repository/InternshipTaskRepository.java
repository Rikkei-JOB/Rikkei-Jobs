package com.rikkei.jobs.profile.repository;
import com.rikkei.jobs.profile.entity.InternshipTask;
import java.util.*;
import org.springframework.data.jpa.repository.JpaRepository;
public interface InternshipTaskRepository extends JpaRepository<InternshipTask, UUID> {
    List<InternshipTask> findAllByInternshipId(UUID internshipId);
    List<InternshipTask> findAllByInternshipIdIn(Collection<UUID> internshipIds);
}
