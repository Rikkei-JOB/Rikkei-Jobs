package com.rikkei.jobs.recruitment.client;
import java.util.List;
public interface InternshipPmClient {
    record BatchOption(String batchId,String batchName) {}
    void ensureMember(String batchId,String lmsUserId);
    List<BatchOption> batches();
}
