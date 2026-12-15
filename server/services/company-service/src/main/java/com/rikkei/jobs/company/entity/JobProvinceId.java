package com.rikkei.jobs.company.entity;

import java.io.Serializable;
import java.util.UUID;

public record JobProvinceId(UUID jobId, String provinceCode) implements Serializable {
}
