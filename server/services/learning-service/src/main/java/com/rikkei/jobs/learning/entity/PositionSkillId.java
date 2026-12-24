package com.rikkei.jobs.learning.entity;

import java.io.Serializable;
import java.util.UUID;

public record PositionSkillId(UUID positionId, UUID skillId) implements Serializable {
}
