package com.castly.support;

import static com.castly.api.ActorDatabase.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Purpose-limited content redaction. No client endpoint or administrator credential can run it. */
public final class RetentionWorker implements AutoCloseable {
  private final DataSource source;private final JdbcClient db;private final TransactionTemplate transactions;
  private UUID pending;
  public RetentionWorker(DataSource source) {
    this.source=source;this.db=JdbcClient.create(source);this.transactions=new TransactionTemplate(new DataSourceTransactionManager(source));requireRole();
  }
  private void requireRole() {
    boolean safe=db.sql("select current_user='castly_retention_worker' and session_user='castly_retention_worker' and (select usename from pg_stat_activity where pid=pg_backend_pid())='castly_retention_worker' and not rolsuper and not rolbypassrls and not rolcreatedb and not rolcreaterole and not rolreplication and not exists(select 1 from pg_auth_members where member=pg_roles.oid) and not exists(select 1 from pg_class where relowner=pg_roles.oid and relkind in('r','p')) and not has_schema_privilege(current_user,'auth','USAGE') from pg_roles where rolname=current_user").query(Boolean.class).single();
    if(!safe)throw new IllegalStateException("Dedicated restricted non-owner retention login required");
  }
  public Map<String,Object> batch(UUID key,int caseLimit,int rowLimit,boolean dryRun) {
    if(key==null||caseLimit<1||caseLimit>100||rowLimit<1||rowLimit>500)throw new IllegalArgumentException("Retention batch bounds exceeded");
    return transactions.execute(status->{
      requireRole();
      var prior=rows(db.sql("select * from support_private.retention_runs where id=:key").param("key",key));
      if(!prior.isEmpty()) {
        var row=prior.getFirst();
        if(((Number)row.get("requested_case_limit")).intValue()!=caseLimit||((Number)row.get("requested_row_limit")).intValue()!=rowLimit||!row.get("dry_run").equals(dryRun))throw new IllegalArgumentException("Retention key belongs to another command");return row;
      }
      db.sql("insert into support_private.retention_runs(id,requested_case_limit,requested_row_limit,dry_run) values(:key,:cases,:rows,:dry) on conflict(id) do nothing").param("key",key).param("cases",caseLimit).param("rows",rowLimit).param("dry",dryRun).update();
      var result=one(db.sql("select * from support_private.retention_runs where id=:key").param("key",key));
      if(((Number)result.get("requested_case_limit")).intValue()!=caseLimit||((Number)result.get("requested_row_limit")).intValue()!=rowLimit||!result.get("dry_run").equals(dryRun))throw new IllegalArgumentException("Retention key belongs to another command");
      return result;
    });
  }
  public synchronized void tick() {
    if(pending==null)pending=UUID.randomUUID();batch(pending,25,100,false);pending=null;
  }
  @Override public void close() throws Exception {if(source instanceof AutoCloseable closeable)closeable.close();}
}
