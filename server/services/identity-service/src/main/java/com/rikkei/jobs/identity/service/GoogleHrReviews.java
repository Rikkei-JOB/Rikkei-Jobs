package com.rikkei.jobs.identity.service;

import com.rikkei.jobs.identity.dto.request.EmployerProfile;
import com.rikkei.jobs.common.config.security.principle.Role;
import com.rikkei.jobs.identity.config.exception.ApiException;
import com.rikkei.jobs.identity.config.exception.ErrorCode;
import com.rikkei.jobs.identity.entity.User;
import com.rikkei.jobs.identity.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class GoogleHrReviews {
    private final JdbcTemplate db;
    private final UserRepository users;
    private final Clock clock;
    private final org.springframework.security.crypto.password.PasswordEncoder encoder;

    public record Item(UUID id, String email, String fullName, String companyName, Instant createdAt, UUID companyId,
                       String method, String companyEmail, String companyPhone, String companyType, String industry,
                       String address, String website, String gender, String recruiterPhone) {}
    private record Entry(String subject, String status, UUID linkedId, UUID companyId) {}

    private Entry lookup(String email) {
        return db.query("select * from google_hr_requests where email=?", (rs, n) ->
                new Entry(rs.getString("google_subject"), rs.getString("status"),
                        rs.getObject("linked_user_id", UUID.class), rs.getObject("company_id", UUID.class)), email)
                .stream().findFirst().orElse(null);
    }

    public boolean awaitingProvision(String email) {
        Entry row = lookup(email);
        return row != null && row.linkedId() == null && row.status().equals("PENDING");
    }

    public void checkPasswordLogin(User user) {
        if (user.getRole() != Role.HR) return;
        Entry row = lookup(user.getEmail());
        if (row != null && !"APPROVED".equals(row.status())) throw blocked(row.status());
    }

    public boolean approved(GoogleIdentity.Account account, User user) {
        Entry row = lookup(account.email());
        if (row == null) return false;
        if (row.subject() == null) {
            if (!"APPROVED".equals(row.status())) throw blocked(row.status());
            throw new ApiException(ErrorCode.REGISTRATION_EXISTS, "Tài khoản này đã đăng ký bằng mật khẩu. Vui lòng đăng nhập bằng email.");
        }
        if (!row.subject().equals(account.subject())) throw new ApiException(ErrorCode.UNAUTHORIZED);
        if (!"APPROVED".equals(row.status())) throw blocked(row.status());
        if (user == null || !user.getId().equals(row.linkedId()) || !user.getCompanyId().equals(row.companyId())
                || !java.util.Objects.equals(row.subject(),user.getGoogleSubject())) throw new ApiException(ErrorCode.UNAUTHORIZED);
        return true;
    }

    private ApiException blocked(String status) {
        return new ApiException("PENDING".equals(status) ? ErrorCode.GOOGLE_PENDING : ErrorCode.GOOGLE_REJECTED);
    }

    @Transactional
    public void register(String email, String password, EmployerProfile profile) {
        if (users.existsByEmail(email) || lookup(email) != null) throw new ApiException(ErrorCode.REGISTRATION_EXISTS);
        submit(email, null, null, profile, encoder.encode(password));
    }

    public void submit(String email, String subject, User user, EmployerProfile profile, String hash) {
        try {
            db.update("""
                    insert into google_hr_requests(id,email,google_subject,full_name,company_name,status,linked_user_id,company_id,
                        password_hash,company_email,company_phone,company_type,industry,address,website,gender,recruiter_phone)
                    values(?,?,?,?,?,'PENDING',?,?,?,?,?,?,?,?,?,?,?)
                    """, UUID.randomUUID(), email, subject, profile.fullName().trim(), profile.companyName().trim(),
                    user == null ? null : user.getId(), user == null ? null : user.getCompanyId(), hash,
                    profile.companyEmail(), profile.companyPhone(), profile.companyType(), profile.industry(),
                    profile.address().trim(), profile.website(), profile.gender(), profile.recruiterPhone());
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ApiException(ErrorCode.REGISTRATION_EXISTS);
        }
        if (user != null) user.revokeSessions();
    }

    public List<Item> pending() {
        return db.query("""
                select r.id,r.email,r.full_name,r.company_name,r.created_at,u.company_id,
                       case when r.google_subject is null then 'EMAIL' else 'GOOGLE' end,
                       r.company_email,r.company_phone,r.company_type,r.industry,r.address,r.website,r.gender,r.recruiter_phone
                from google_hr_requests r left join users u on r.email=u.email and u.role='HR'
                where r.status='PENDING' order by r.created_at,r.id limit 100
                """, (rs, n) -> new Item(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getObject(6, UUID.class),
                rs.getString(7),rs.getString(8),rs.getString(9),rs.getString(10),rs.getString(11),rs.getString(12),
                rs.getString(13),rs.getString(14),rs.getString(15)));
    }

    @Transactional
    public void decide(UUID id, boolean approve, UUID companyId, UUID reviewer) {
        String email = db.query("select email from google_hr_requests where id=? and status='PENDING' for update",
                (rs,n) -> rs.getString(1), id).stream().findFirst()
                .orElseThrow(() -> new ApiException(ErrorCode.GOOGLE_REVIEW_CONFLICT));
        Entry row = lookup(email);
        User user = users.lockByEmail(email).orElse(null);
        if (approve) {
            if (user == null || user.getRole() != Role.HR || companyId == null || !companyId.equals(user.getCompanyId())
                    || user.isLoginBlocked() || user.isLockedAt(clock.instant())
                    || (row.linkedId() != null && (!row.linkedId().equals(user.getId()) || !companyId.equals(row.companyId())))
                    || (user.getGoogleSubject() != null && !java.util.Objects.equals(row.subject(),user.getGoogleSubject()))) {
                throw new ApiException(ErrorCode.GOOGLE_REVIEW_CONFLICT);
            }
            if (row.subject() == null) {
                if (user.getPasswordHash() != null) throw new ApiException(ErrorCode.GOOGLE_REVIEW_CONFLICT);
                String hash = db.queryForObject("select password_hash from google_hr_requests where id=?",String.class,id);
                if (hash == null) throw new ApiException(ErrorCode.GOOGLE_REVIEW_CONFLICT);
                user.setPasswordHash(hash);
            } else {
                user.setGoogleSubject(row.subject());
            }
            user.revokeSessions();
        }
        db.update("""
                update google_hr_requests set status=?, password_hash=null, reviewed_by=?, reviewed_at=current_timestamp,
                  linked_user_id=?, company_id=? where id=?
                """, approve ? "APPROVED" : "REJECTED", reviewer, user == null ? null : user.getId(),
                user == null ? null : user.getCompanyId(), id);
    }
}
