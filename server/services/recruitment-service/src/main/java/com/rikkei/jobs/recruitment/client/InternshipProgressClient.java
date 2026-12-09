package com.rikkei.jobs.recruitment.client;
import java.util.*;
import java.math.BigDecimal;
import java.time.Instant;
public interface InternshipProgressClient {
    record Key(UUID userId,String batchId) {}
    record Progress(UUID userId,String batchId,String batchName,String mentorEmail,long acceptedTaskCount,
                    BigDecimal provisionalScore,Instant syncedAt,boolean available) {}
    Map<Key,Progress> lookup(List<Key> keys);
}
