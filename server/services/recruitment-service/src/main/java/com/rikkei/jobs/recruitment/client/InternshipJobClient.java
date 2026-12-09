package com.rikkei.jobs.recruitment.client;
import java.util.*;
public interface InternshipJobClient {
    record Context(UUID jobId,UUID companyId,String companyName,String title,String type,String status,String preferredBatch,Integer durationWeeks) {}
    record ContextPage(List<Context> items,long total,int page,int size) {}
    Context get(UUID jobId);
    ContextPage demands(int page,int size);
    ContextPage demands(int page,int size,String q);
    List<Context> lookup(List<UUID> ids);
}
