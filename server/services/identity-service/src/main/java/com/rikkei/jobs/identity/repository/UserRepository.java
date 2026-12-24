package com.rikkei.jobs.identity.repository;

import com.rikkei.jobs.identity.entity.User;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface UserRepository extends JpaRepository<User, UUID>, JpaSpecificationExecutor<User> {
  Optional<User> findByEmail(String email);

  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @Query("select u from User u where u.email = :email")
  Optional<User> lockByEmail(String email);

  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @Query("select u from User u where u.id = :id")
  Optional<User> lockById(UUID id);

  @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
  @Query("select u from User u where u.id in :ids order by u.id")
  List<User> lockAllById(java.util.Collection<UUID> ids);

  List<User> findAllByEmailInAndRole(
      List<String> emails, com.rikkei.jobs.common.config.security.principle.Role role);

  Optional<User> findByLmsUserId(String lmsUserId);

  boolean existsByEmail(String email);

  /** Trang quản trị: mỗi dòng là [role, số tài khoản]. */
  @Query("select u.role, count(u) from User u group by u.role")
  List<Object[]> countByRole();

  /**
   * Số tài khoản bị cán bộ/quản trị khoá (lockedAt khác null), không tính khoá tạm do nhập sai mật
   * khẩu.
   */
  long countByLockedAtIsNotNull();
}
