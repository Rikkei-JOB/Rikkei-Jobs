package com.rikkei.jobs.recruitment.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

/** Khoá ghép của invitation_pref_levels. */
public class InvitationPrefLevelId implements Serializable {
    private UUID userId;
    private String level;

    public InvitationPrefLevelId() {}
    public InvitationPrefLevelId(UUID userId, String level) { this.userId = userId; this.level = level; }

    @Override public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof InvitationPrefLevelId other)) return false;
        return Objects.equals(userId, other.userId) && Objects.equals(level, other.level);
    }
    @Override public int hashCode() { return Objects.hash(userId, level); }
}
