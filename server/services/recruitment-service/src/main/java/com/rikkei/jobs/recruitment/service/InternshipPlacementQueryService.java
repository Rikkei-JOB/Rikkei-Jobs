package com.rikkei.jobs.recruitment.service;
import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.repository.*;
import com.rikkei.jobs.recruitment.entity.*;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.common.config.exception.*;
import com.rikkei.jobs.common.dto.response.PageResponse;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @RequiredArgsConstructor
public class InternshipPlacementQueryService {
    private final InternshipJobClient jobs;
    private final InternshipPlacementRepository placements;
    private final IdentityCandidateClient identities;
    private final InternshipProgressClient progress;
    private final JdbcTemplate jdbc;
    public record Demand(InternshipJobClient.Context job,long waitingCandidateCount) {}
    public record Candidate(UUID applicationId,UUID userId,String fullName) {}
    public record Intern(InternshipPlacement placement,String fullName,String jobTitle,String batchName,
        String mentorEmail,Long acceptedTaskCount,java.math.BigDecimal provisionalScore,
        java.time.Instant syncedAt,String progressStatus) {}
    public static void validatePage(int page,int size) {
        if(page<1 || size<1 || size>100) throw new BadRequestException("Phân trang không hợp lệ");
    }
    public PageResponse<Map<String,Object>> demands(int page,int size) {
        validatePage(page,size);var source=jobs.demands(page,size);
        List<Map<String,Object>> items=source.items().stream().map(j->{
            Map<String,Object> row=new LinkedHashMap<>();row.put("jobId",j.jobId());row.put("companyId",j.companyId());
            row.put("companyName",j.companyName());row.put("title",j.title());row.put("preferredBatch",j.preferredBatch());
            row.put("durationWeeks",j.durationWeeks());
            row.put("waitingCandidateCount",jdbc.queryForObject("select count(distinct a.user_id) from recruitment.applications a where a.job_id=? and a.status='HIRED' and not exists (select 1 from recruitment.internship_placements p where p.user_id=a.user_id and p.status='PLACED')",Long.class,j.jobId()));
            return row;
        }).toList();
        return new PageResponse<>(items,source.total(),page,size);
    }
    @Transactional(readOnly=true)
    public PageResponse<Candidate> candidates(UUID jobId,int page,int size) {
        validatePage(page,size);var job=jobs.get(jobId);
        if(!"INTERNSHIP".equals(job.type()) || !"APPROVED".equals(job.status())) throw new ConflictException("JD chưa phải nhu cầu thực tập đã duyệt");
        String from=" from recruitment.applications a where a.job_id=? and a.status='HIRED' and not exists (select 1 from recruitment.internship_placements p where p.user_id=a.user_id and p.status='PLACED')";
        long total=jdbc.queryForObject("select count(*)"+from,Long.class,jobId);
        var rows=jdbc.query("select a.id,a.user_id"+from+" order by a.user_id,a.id limit ? offset ?",
            (rs,n)->new Candidate(rs.getObject(1,UUID.class),rs.getObject(2,UUID.class),null),jobId,size,(long)(page-1)*size);
        var names=identities.getBatch(rows.stream().map(Candidate::userId).distinct().toList());
        return new PageResponse<>(rows.stream().map(c->new Candidate(c.applicationId(),c.userId(),names.get(c.userId()).fullName())).toList(),total,page,size);
    }
    @Transactional(readOnly=true)
    public PageResponse<InternshipPlacement> history(String status,UUID jobId,UUID userId,int page,int size) {
        validatePage(page,size);
        if(status!=null && !List.of("PLACED","CANCELLED").contains(status)) throw new BadRequestException("Trạng thái không hợp lệ");
        var result=placements.findAll((r,q,cb)->{
            List<jakarta.persistence.criteria.Predicate> p=new ArrayList<>();
            if(status!=null)p.add(cb.equal(r.get("status"),status));
            if(jobId!=null)p.add(cb.equal(r.get("jobId"),jobId));
            if(userId!=null)p.add(cb.equal(r.get("userId"),userId));
            return cb.and(p.toArray(jakarta.persistence.criteria.Predicate[]::new));
        },PageRequest.of(page-1,size,Sort.by(Sort.Direction.DESC,"placedAt","id")));
        return PageResponse.of(result,result.getContent());
    }
    @Transactional(readOnly=true)
    public PageResponse<Map<String,Object>> companyInterns(UUID companyId,int page,int size) {
        validatePage(page,size);
        if(companyId==null) throw new ForbiddenException("Tài khoản chưa liên kết doanh nghiệp");
        String from=" from recruitment.internship_placements p join recruitment.applications a on a.id=p.application_id where p.status='PLACED' and a.company_id=?";
        long total=jdbc.queryForObject("select count(*)"+from,Long.class,companyId);
        var rows=jdbc.query("select p.id,p.user_id,p.job_id,p.application_id,p.batch_id,p.status,p.placed_by,p.placed_at,a.job_title"+from+" order by p.placed_at desc,p.id limit ? offset ?",(rs,n)->{
            Map<String,Object> row=new LinkedHashMap<>();
            for(String key:List.of("id","user_id","job_id","application_id","placed_by")) {
                String camel=switch(key){case "user_id"->"userId";case "job_id"->"jobId";case "application_id"->"applicationId";case "placed_by"->"placedBy";default->key;};
                row.put(camel,rs.getObject(key,UUID.class));
            }
            row.put("batchId",rs.getString("batch_id"));row.put("status",rs.getString("status"));
            row.put("placedAt",rs.getTimestamp("placed_at").toInstant());row.put("jobTitle",rs.getString("job_title"));
            row.put("companyId",companyId);return row;
        },companyId,size,(long)(page-1)*size);
        var names=identities.getBatch(rows.stream().map(r->(UUID)r.get("userId")).distinct().toList());
        var keys=rows.stream().map(r->new InternshipProgressClient.Key((UUID)r.get("userId"),(String)r.get("batchId"))).toList();
        Map<InternshipProgressClient.Key,InternshipProgressClient.Progress> snapshots;
        try {snapshots=progress.lookup(keys);}catch(RecruitmentDependencyException e){snapshots=Map.of();}
        for(var row:rows) {
            row.put("fullName",names.get((UUID)row.get("userId")).fullName());
            var p=snapshots.get(new InternshipProgressClient.Key((UUID)row.get("userId"),(String)row.get("batchId")));
            row.put("progressStatus",p==null?"UNAVAILABLE":p.available()?"AVAILABLE":"NOT_SYNCED");
            row.put("batchName",p==null?null:p.batchName());row.put("mentorEmail",p==null?null:p.mentorEmail());
            row.put("acceptedTaskCount",p==null?null:p.acceptedTaskCount());row.put("provisionalScore",p==null?null:p.provisionalScore());
            row.put("syncedAt",p==null?null:p.syncedAt());
        }
        return new PageResponse<>(rows,total,page,size);
    }
}
