package com.rikkei.jobs.learning.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Kỹ năng yêu cầu của một vị trí mục tiêu; skill_id là id danh mục của profile-service, không có FK chéo schema. */
@Entity
@Table(name = "position_skills")
@IdClass(PositionSkillId.class)
@Getter
@Setter
@NoArgsConstructor
public class PositionSkill {

    @Id
    @Column(name = "position_id")
    private UUID positionId;

    @Id
    @Column(name = "skill_id")
    private UUID skillId;

    @Column(nullable = false)
    private boolean mandatory;

    @Column(name = "min_score", nullable = false)
    private int minScore;

    public PositionSkill(UUID positionId, UUID skillId, boolean mandatory, int minScore) {
        this.positionId = positionId;
        this.skillId = skillId;
        this.mandatory = mandatory;
        this.minScore = minScore;
    }
}
