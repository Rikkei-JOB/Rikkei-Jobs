package com.rikkei.jobs.learning.entity;

import java.io.Serializable;
import java.util.UUID;

/** Khoá ghép (pathId, stepOrder) của {@link LearningPathStep}; record tự sinh equals/hashCode. */
public record LearningPathStepId(UUID pathId, int stepOrder) implements Serializable {
}
