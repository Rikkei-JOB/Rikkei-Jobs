package com.rikkei.jobs.recruitment.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Khoá ghép của invitation_blocks. */
public class InvitationBlockId implements Serializable {
    private UUID userId;
    private UUID companyId;

    public InvitationBlockId() {}
    public InvitationBlockId(UUID userId, UUID companyId) { this.userId = userId; this.companyId = companyId; }

    @Override public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof InvitationBlockId other)) return false;
        return Objects.equals(userId, other.userId) && Objects.equals(companyId, other.companyId);
    }
    @Override public int hashCode() { return Objects.hash(userId, companyId); }
}
