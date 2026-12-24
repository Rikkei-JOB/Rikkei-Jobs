package com.rikkei.jobs.recruitment;

import com.rikkei.jobs.recruitment.client.*;
import com.rikkei.jobs.recruitment.service.*;
import com.rikkei.jobs.common.config.security.principle.*;
import java.lang.reflect.*;
import java.sql.*;
import java.util.*;
import javax.sql.DataSource;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DelegatingDataSource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/** Counts real JDBC executions, including JdbcTemplate SQL that Hibernate statistics miss. */
class JobBoardSqlBudgetTest extends ApplicationIntegrationSupport {
    @ParameterizedTest @ValueSource(ints={10,100,1000})
    void oneActualSqlAndBoundedEnrichmentBatches(int count) {
        jdbc.update("""
            insert into recruitment.applications(id,job_id,user_id,company_id,job_title,company_name,cv_id,
              cv_snapshot_url,status,created_at,updated_at)
            select gen_random_uuid(),?,gen_random_uuid(),?,'Java','Rikkei',gen_random_uuid(),'/cv','SUBMITTED',
              ?::timestamptz - n * interval '1 second',?::timestamptz from generate_series(1,?) n
            """,job,company,NOW.toString(),NOW.toString(),count);
        var sql=new ArrayList<String>();
        var counted=new JdbcTemplate(counting(jdbc.getDataSource(),sql));
        var identities=mock(IdentityCandidateClient.class);var scores=mock(MatchScoreBatchClient.class);
        when(identities.getBatch(anyList())).thenAnswer(a->{var result=new HashMap<UUID,CandidateIdentity>();for(UUID id:a.<List<UUID>>getArgument(0))result.put(id,new CandidateIdentity(id,"Nguyễn","a@example.test"));return result;});
        when(scores.get(eq(job),anyList(),anyString(),eq(false))).thenReturn(Map.of());
        var service=new JobBoardService(new JobBoardRepository(counted),jobs,identities,scores,clock,"test-secret");
        var board=service.board(new AuthPrincipal(UUID.randomUUID(),Role.HR,company),job,"Bearer",null,null,null,"ALL",30,null,null,null);
        assertThat(board.columns().getFirst().count()).isEqualTo(count);
        assertThat(board.columns().getFirst().items()).hasSize(Math.min(count,30));
        assertThat(sql).hasSize(1);assertThat(sql.getFirst()).contains("where a.job_id=?","s.status='SCHEDULED'","t.start_at>?");
        int batches=(count+99)/100;
        verify(identities,times(batches)).getBatch(argThat(ids->ids.size()<=100));
        verify(scores,times(batches)).get(eq(job),argThat(ids->ids.size()<=100),anyString(),eq(false));
        System.out.printf("UT04_SQL_EVIDENCE applicants=%d actualJdbcStatements=%d identityBatches=%d matchingBatches=%d cards=%d%nSQL=%s%n",count,sql.size(),batches,batches,board.columns().getFirst().items().size(),sql.getFirst().replace('\n',' '));
    }
    private static DataSource counting(DataSource source,List<String> sql) {
        return new DelegatingDataSource(source){@Override public Connection getConnection() throws SQLException {
            Connection connection=super.getConnection();
            return (Connection)Proxy.newProxyInstance(Connection.class.getClassLoader(),new Class<?>[]{Connection.class},(proxy,method,args)->{
                Object result=invoke(method,connection,args);
                if(method.getName().equals("prepareStatement")) {
                    var statement=(PreparedStatement)result;String query=(String)args[0];
                    return Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),new Class<?>[]{PreparedStatement.class},(p,m,a)->{
                        if(m.getName().startsWith("execute"))sql.add(query);
                        return invoke(m,statement,a);
                    });
                }
                return result;
            });
        }};
    }
    private static Object invoke(Method method,Object target,Object[] args) throws Throwable {
        try{return method.invoke(target,args);}catch(InvocationTargetException ex){throw ex.getCause();}
    }
}
