package com.rikkei.jobs.learning.entity;

import java.io.Serializable;
import java.util.UUID;

public record GapResultId(UUID userId, TargetType targetType, UUID targetId, UUID skillId) implements Serializable {
}
