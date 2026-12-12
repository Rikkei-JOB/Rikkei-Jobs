package com.rikkei.jobs.recruitment.client;
import java.util.*;
import java.math.BigDecimal;
import java.time.Instant;
public interface InternshipProgressClient {
    record Key(UUID userId,String batchId) {}
    record Progress(UUID userId,String batchId,String batchName,String mentorEmail,long acceptedTaskCount,
                    BigDecimal provisionalScore,Instant syncedAt,boolean available) {}
    record Detail(boolean available,com.fasterxml.jackson.databind.JsonNode detail) {}
    Detail detail(UUID userId,String batchId,int page,int size);
    Map<Key,Progress> lookup(List<Key> keys);
}
