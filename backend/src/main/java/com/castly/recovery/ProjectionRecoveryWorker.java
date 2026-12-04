package com.castly.recovery;

import static com.castly.api.ActorDatabase.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** Explicit operator-driven maintenance. No Spring bean, scheduler, administrative endpoint or default login. */
public final class ProjectionRecoveryWorker {
 private final JdbcClient db;private final TransactionTemplate transactions;private final ObjectMapper json=new ObjectMapper();
 public ProjectionRecoveryWorker(DataSource source) {
  db=JdbcClient.create(Objects.requireNonNull(source));transactions=new TransactionTemplate(new DataSourceTransactionManager(source));transactions.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);transactions.setTimeout(15);requireRole();
 }
 private void requireRole() {
  boolean safe=db.sql("select current_user='castly_projection_worker' and session_user='castly_projection_worker' and (select usename from pg_stat_activity where pid=pg_backend_pid())='castly_projection_worker' and not rolsuper and not rolbypassrls and not rolcreatedb and not rolcreaterole and not rolreplication and not exists(select 1 from pg_auth_members where member=pg_roles.oid) and not exists(select 1 from pg_class where relowner=pg_roles.oid and relkind in('r','p','v','m')) and not has_schema_privilege(current_user,'auth','USAGE') and not has_database_privilege(current_user,current_database(),'TEMP') and not has_database_privilege(current_user,current_database(),'CREATE') and not exists(select 1 from pg_namespace n where has_schema_privilege(current_user,n.oid,'CREATE')) from pg_roles where rolname=current_user").query(Boolean.class).single();
  if(!safe)throw new IllegalStateException("Dedicated restricted non-owner projection login required");
 }
 private static void bounds(UUID key,UUID run,int bound) {if(key==null||run==null||bound<1||bound>500)throw new IllegalArgumentException("Recovery command bounds exceeded");}
 private String encode(Map<String,?> bucket) {try{return json.writeValueAsString(bucket);}catch(JsonProcessingException failure){throw new IllegalArgumentException("Invalid reviewed recovery bucket",failure);}}
 public Map<String,Object> start(UUID key,UUID run,String family,Map<String,?> bucket,boolean dryRun,int bound) {
  if(family==null||!Set.of("operations","totals","daily","windows","registrations","inventory","lifecycle").contains(family)||bucket==null||bucket.size()>5)throw new IllegalArgumentException("Reviewed recovery family required");
  return command(key,run,"START",family,encode(bucket),dryRun,bound);
 }
 public Map<String,Object> step(UUID key,UUID run,int bound){return command(key,run,"STEP",null,null,true,bound);}
 public Map<String,Object> publish(UUID key,UUID run){return command(key,run,"PUBLISH",null,null,true,1);}
 public Map<String,Object> restart(UUID key,UUID run){return command(key,run,"RESTART",null,null,true,1);}
 public Map<String,Object> fail(UUID key,UUID run){return command(key,run,"FAIL",null,null,true,1);}
 public Map<String,Object> refreshInventory(UUID key,UUID account,boolean dryRun) {
  if(account==null)throw new IllegalArgumentException("Canonical account reference required");
  return command(key,key,"REFRESH_INVENTORY",null,encode(Map.of("user_id",account.toString())),dryRun,1);
 }
 public Map<String,Object> state(UUID run) {
  Objects.requireNonNull(run);return transactions.execute(status->{requireRole();return one(db.sql("select id,family,definition_version,state,dry_run,batches,differences,repaired_cells,created_at,updated_at,finished_at,error_code from recovery_private.runs where id=:run").param("run",run));});
 }
 private Map<String,Object> command(UUID key,UUID run,String action,String family,String bucket,boolean dryRun,int bound) {
  bounds(key,run,bound);
  return transactions.execute(status->{
   requireRole();db.sql("select set_config('statement_timeout','10000',true),set_config('lock_timeout','3000',true)").query().singleRow();
   db.sql("insert into recovery_private.commands(id,action,run_id,family,bucket,dry_run,batch_limit) values(:id,:action,:run,:family,cast(:bucket as jsonb),:dry,:bound) on conflict(id) do nothing").param("id",key).param("action",action).param("run",run).param("family",family).param("bucket",bucket).param("dry",dryRun).param("bound",bound).update();
   var command=one(db.sql("select action,run_id,family,bucket::text as bucket,dry_run,batch_limit from recovery_private.commands where id=:id").param("id",key));
   if(!Objects.equals(action,command.get("action"))||!run.toString().equals(command.get("run_id").toString())||!Objects.equals(family,command.get("family"))||!Objects.equals(dryRun,command.get("dry_run"))||bound!=((Number)command.get("batch_limit")).intValue()||!sameJson(bucket,(String)command.get("bucket")))throw new IllegalArgumentException("Recovery key belongs to another command");
   return one(db.sql("select id,family,definition_version,state,dry_run,batches,differences,repaired_cells,created_at,updated_at,finished_at,error_code from recovery_private.runs where id=:run").param("run",run));
  });
 }
 private boolean sameJson(String a,String b){if(a==null||b==null)return a==null&&b==null;try{return json.readTree(a).equals(json.readTree(b));}catch(JsonProcessingException invalid){return false;}}
}
