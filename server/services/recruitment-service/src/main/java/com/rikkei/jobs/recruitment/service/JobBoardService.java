package com.rikkei.jobs.recruitment.service;

import com.rikkei.jobs.common.config.exception.*;
import com.rikkei.jobs.common.config.security.principle.*;
import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.config.RecruitmentDependencyException;
import com.rikkei.jobs.recruitment.dto.integration.JobApplicationContext;
import com.rikkei.jobs.recruitment.dto.request.OnboardingFilter;
import com.rikkei.jobs.recruitment.entity.ApplicationStatus;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JobBoardService {
    private final JobBoardRepository repository;
    private final JobApplicationClient jobs;
    private final IdentityCandidateClient identities;
    private final MatchScoreBatchClient matches;
    private final Clock clock;
    private final String cursorKey;
    public JobBoardService(JobBoardRepository repository,JobApplicationClient jobs,IdentityCandidateClient identities,
        MatchScoreBatchClient matches,Clock clock,@Value("${app.jwt.secret}") String cursorKey) {
        this.repository=repository;this.jobs=jobs;this.identities=identities;this.matches=matches;this.clock=clock;this.cursorKey=cursorKey;
    }
    private static final List<ApplicationStatus> STATUSES=List.of(ApplicationStatus.SUBMITTED,ApplicationStatus.SCREENING,
        ApplicationStatus.INTERVIEW,ApplicationStatus.OFFER,ApplicationStatus.HIRED,ApplicationStatus.REJECTED);
    public record Card(UUID applicationId,String candidateName,BigDecimal matchScore,Instant matchComputedAt,
        boolean matchStale,Instant appliedAt,Instant nextInterviewAt,Instant onboardConfirmedAt) {}
    public record Column(ApplicationStatus status,long count,boolean hasMore,String nextCursor,List<Card> items) {}
    public record Board(UUID jobId,String jobTitle,UUID companyId,String companyName,boolean readOnly,
        long withdrawnCount,boolean matchDataAvailable,List<Column> columns) {}
    public record Refresh(int processed,int total,int failedCount,String nextCursor,boolean done) {}

    public Board board(AuthPrincipal actor,UUID job,String bearer,String q,BigDecimal min,BigDecimal max,
        String matchState,int limit,ApplicationStatus status,String cursor,OnboardingFilter onboarding) {
        var context=authorize(actor,job); limit(limit);
        if (onboarding != null && status != null && status != ApplicationStatus.HIRED) throw invalid();
        var selectedStatus = onboarding == null ? status : ApplicationStatus.HIRED;
        String state=matchState==null?"ALL":matchState;
        if(!Set.of("ALL","AVAILABLE","MISSING","STALE").contains(state)
            || min!=null&&(min.signum()<0 || min.compareTo(BigDecimal.valueOf(100))>0)
            || max!=null&&(max.signum()<0 || max.compareTo(BigDecimal.valueOf(100))>0)
            || min!=null&&max!=null&&min.compareTo(max)>0) throw invalid();
        String query=normalize(q);
        String scope=digest(job+"|"+query+"|"+decimal(min)+"|"+decimal(max)+"|"+state+"|"+limit
            +(onboarding==null?"":"|"+onboarding));
        String[] anchor=cursor==null?null:decode(cursor,scope);
        if(anchor!=null&&(selectedStatus==null || anchor.length!=4 || !selectedStatus.name().equals(anchor[1]))) throw invalid();
        var rows=repository.rows(job,clock.instant());
        if (onboarding != null) {
            rows = rows.stream().filter(row -> row.status() == ApplicationStatus.HIRED
                && (row.onboardConfirmedAt() != null) == (onboarding == OnboardingFilter.CONFIRMED)).toList();
        }
        var users=rows.stream().map(JobBoardRepository.Row::userId).distinct().toList();
        var names=new HashMap<UUID,CandidateIdentity>(); var scores=new HashMap<UUID,MatchScoreBatchClient.Score>();
        boolean available=true;
        for(int from=0;from<users.size();from+=100) {
            var batch=users.subList(from,Math.min(from+100,users.size()));
            var identitiesBatch=identities.getBatch(batch);
            if(identitiesBatch==null || !identitiesBatch.keySet().containsAll(batch))
                throw new RecruitmentDependencyException(502,"INVALID_CANDIDATE_IDENTITY","Thông tin ứng viên không hợp lệ.");
            names.putAll(identitiesBatch);
            try {scores.putAll(matches.get(job,batch,bearer,false));}
            catch(RecruitmentDependencyException ex){available=false;}
        }
        if(!available) {
            if(!state.equals("ALL") || min!=null || max!=null) throw new RecruitmentDependencyException(503,"MATCH_UNAVAILABLE","Chưa thể lọc theo điểm khớp. Vui lòng thử lại.");
            scores.clear();
        }
        var filtered=rows.stream().filter(r->normalize(names.get(r.userId()).fullName()).contains(query)).filter(r->{
            var score=scores.get(r.userId());
            return (state.equals("ALL") || state.equals("MISSING")&&score==null || state.equals("AVAILABLE")&&score!=null || state.equals("STALE")&&score!=null&&score.stale())
                && (min==null || score!=null&&score.score().compareTo(min)>=0)
                && (max==null || score!=null&&score.score().compareTo(max)<=0);
        }).toList();
        var columns=new ArrayList<Column>();var displayed=new ArrayList<>(STATUSES);
        if(selectedStatus==ApplicationStatus.WITHDRAWN)displayed.add(selectedStatus);
        for(var column:displayed) {
            var all=filtered.stream().filter(r->r.status()==column).toList();
            var remaining=all;
            if(anchor!=null && column==selectedStatus) {
                try {
                    Instant after=Instant.parse(anchor[2]);UUID id=UUID.fromString(anchor[3]);
                    remaining=all.stream().filter(r->r.appliedAt().isBefore(after)
                        || r.appliedAt().equals(after)&&r.applicationId().toString().compareTo(id.toString())<0).toList();
                } catch(java.time.format.DateTimeParseException | IllegalArgumentException ex){throw invalid();}
            }
            var selected=selectedStatus!=null && column!=selectedStatus?List.<JobBoardRepository.Row>of():remaining.subList(0,Math.min(limit,remaining.size()));
            boolean more=!selected.isEmpty() && remaining.size()>selected.size();
            String next=null;
            if(more){var last=selected.getLast();next=encode(scope,column.name(),last.appliedAt().toString(),last.applicationId().toString());}
            var items=selected.stream().map(r->{var score=scores.get(r.userId());return new Card(r.applicationId(),names.get(r.userId()).fullName(),score==null?null:score.score(),score==null?null:score.computedAt(),score!=null&&score.stale(),r.appliedAt(),r.nextInterviewAt(),r.onboardConfirmedAt());}).toList();
            columns.add(new Column(column,all.size(),more,next,items));
        }
        return new Board(job,context.jobTitle(),context.companyId(),context.companyName(),actor.getRole()==Role.STAFF,
            filtered.stream().filter(r->r.status()==ApplicationStatus.WITHDRAWN).count(),available,columns);
    }
    public Refresh refresh(AuthPrincipal actor,UUID job,String bearer,String cursor,int limit) {
        authorize(actor,job); limit(limit);
        String scope=digest("refresh|"+job+"|"+limit);String[] anchor=cursor==null?null:decode(cursor,scope);
        var users=repository.applicants(job);int offset=0;
        if(anchor!=null){if(anchor.length!=2)throw invalid();while(offset<users.size()&&!users.get(offset).toString().equals(anchor[1]))offset++;if(offset==users.size())throw invalid();offset++;}
        var batch=users.subList(offset,Math.min(offset+limit,users.size()));int failures=0;
        if(!batch.isEmpty())try {
            var result=matches.get(job,batch,bearer,true);
            failures=(int)batch.stream().filter(id->!result.containsKey(id)||result.get(id).stale()).count();
        }catch(RecruitmentDependencyException ex){failures=batch.size();}
        boolean done=offset+batch.size()>=users.size();
        return new Refresh(batch.size(),users.size(),failures,done?null:encode(scope,batch.getLast().toString()),done);
    }
    private JobApplicationContext authorize(AuthPrincipal actor,UUID job) {
        if(actor==null || actor.getRole()!=Role.HR&&actor.getRole()!=Role.STAFF)throw new ForbiddenException("Chỉ HR hoặc STAFF được xem bảng tuyển dụng.");
        var context=jobs.getContext(job);
        if(context==null || !job.equals(context.jobId()) || actor.getRole()==Role.HR&&(actor.getCompanyId()==null || !actor.getCompanyId().equals(context.companyId())))
            throw new ResourceNotFoundException("Không tìm thấy JD.");
        return context;
    }
    private static void limit(int value){if(value<1||value>100)throw invalid();}
    private static String decimal(BigDecimal value){return value==null?"":value.stripTrailingZeros().toPlainString();}
    private static String normalize(String value){return value==null?"":Normalizer.normalize(value.trim().toLowerCase(Locale.ROOT).replace('đ','d'),Normalizer.Form.NFD).replaceAll("\\p{M}+","").replaceAll("\\s+"," ");}
    private static String digest(String value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));}catch(java.security.NoSuchAlgorithmException ex){throw new IllegalStateException(ex);}}
    private String signature(String payload){try{var mac=javax.crypto.Mac.getInstance("HmacSHA256");mac.init(new javax.crypto.spec.SecretKeySpec(cursorKey.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));}catch(java.security.GeneralSecurityException ex){throw new IllegalStateException(ex);}}
    private String encode(String... values){String payload=String.join("|",values);return Base64.getUrlEncoder().withoutPadding().encodeToString((payload+"|"+signature(payload)).getBytes(StandardCharsets.UTF_8));}
    private String[] decode(String value,String scope){try{if(value.length()>1000)throw invalid();String decoded=new String(Base64.getUrlDecoder().decode(value),StandardCharsets.UTF_8);int split=decoded.lastIndexOf('|');if(split<1)throw invalid();String payload=decoded.substring(0,split);if(!MessageDigest.isEqual(signature(payload).getBytes(StandardCharsets.UTF_8),decoded.substring(split+1).getBytes(StandardCharsets.UTF_8)))throw invalid();var parts=payload.split("\\|",-1);if(!scope.equals(parts[0]))throw invalid();return parts;}catch(IllegalArgumentException ex){throw invalid();}}
    private static BadRequestException invalid(){return new BadRequestException("Bộ lọc, giới hạn hoặc cursor không hợp lệ.");}
}
