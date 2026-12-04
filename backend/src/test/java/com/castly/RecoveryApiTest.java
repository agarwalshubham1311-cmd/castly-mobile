package com.castly;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.castly.recovery.ProjectionRecoveryWorker;
import java.util.*;
import java.util.concurrent.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class RecoveryApiTest extends M734TestSupport {
 @Autowired DataSource business;
 @Autowired com.castly.engagement.EngagementService engagement;
 @Autowired com.castly.engagement.Phase6Settings phase6;
 private DriverManagerDataSource workerSource() {
  return new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:55432/castly_spring_test","castly_projection_worker","projection-local-fixture-only");
 }
 private void enableWorker() throws Exception {owner("alter role castly_projection_worker login password 'projection-local-fixture-only';");}
 private void disableWorker() throws Exception {owner("alter role castly_projection_worker nologin;");}
 private Map<String,?> bucket(String kind,String day){return Map.of("kind",kind,"day",day);}
 private long count(Map<String,Object> row,String name){return ((Number)row.get(name)).longValue();}
 @Test void maintenanceStatusIsPurposeLimitedAndHasNoMutationRoute() throws Exception {
  String session=login(36);
  var result=object(api("GET","/operations/recovery-status",36,session,null).andExpect(status().isOk()));
  assertEquals("projection.recovery.v1",result.get("definition_version"));
  assertEquals("RESTRICTED_COMMAND_ONLY_NO_SCHEDULE",result.get("execution"));
  assertEquals(8,((List<?>)result.get("definitions")).size());
  assertFalse(result.toString().contains("subject_key"));assertFalse(result.toString().contains("expected="));assertFalse(result.toString().contains("bucket="));
  api("GET","/operations/recovery-status",34,login(34),null).andExpect(status().isForbidden());
  api("GET","/operations/recovery-status",35,login(35),null).andExpect(status().isForbidden());
  api("GET","/operations/recovery-status",36,session,null,"aal1",0).andExpect(status().isForbidden());
  api("GET","/operations/recovery-status",0,null,null).andExpect(status().isUnauthorized());
  assertTrue(api("POST","/operations/recovery-status",36,session,"{}").andReturn().getResponse().getStatus()>=400);
 }
 @Test void sharedBusinessConnectionCannotBecomeProjectionWorker() {
  assertThrows(IllegalStateException.class,()->new ProjectionRecoveryWorker(business));
 }
 @Test void checkpointRetryFailureRestartAndConcurrentDuplicateCommandPreserveCounts() throws Exception {
  UUID source=UUID.randomUUID(),run=UUID.randomUUID();String day="2020-06-12";
  enableWorker();
  try {
   owner("insert into admin_private.ops_records(kind,id,status,category,created_at) values('case','"+source+"','OPEN','support','"+day+"');update admin_private.metric_cells set value=value+99 where kind='case' and day='"+day+"' and status='OPEN';");
   var worker=new ProjectionRecoveryWorker(workerSource());
   UUID startKey=UUID.randomUUID();worker.start(startKey,run,"operations",bucket("case",day),false,1);
   worker.start(startKey,run,"operations",bucket("case",day),false,1);
   assertThrows(IllegalArgumentException.class,()->worker.start(startKey,run,"operations",bucket("case",day),true,1));
   var stepKey=UUID.randomUUID();var pool=Executors.newFixedThreadPool(2);
   try {
    List<Callable<Map<String,Object>>> tasks=List.of(()->worker.step(stepKey,run,1),()->worker.step(stepKey,run,1));
    var futures=pool.invokeAll(tasks);
    for(var f:futures)assertEquals("SCANNING",f.get(10,TimeUnit.SECONDS).get("state"));
   } finally {pool.shutdownNow();}
   assertEquals(1,count(worker.state(run),"batches"),"duplicate concurrent key must scan once");
   worker.step(UUID.randomUUID(),run,500);assertEquals("READY",worker.state(run).get("state"));
   // A disposable owner-installed fault after DELETE proves publication and checkpoint roll back together.
   owner("create function recovery_private.fixture_reject_publication() returns trigger language plpgsql security invoker as $$begin if current_user='castly_projection_worker' and new.day='2020-06-12' and new.kind='case' then raise check_violation using message='Synthetic publication failure';end if;return new;end$$;create trigger fixture_reject_publication before insert on admin_private.metric_cells for each row execute function recovery_private.fixture_reject_publication();");
   assertThrows(org.springframework.dao.DataAccessException.class,()->worker.publish(UUID.randomUUID(),run));
   assertEquals("READY",worker.state(run).get("state"),"failed publication cannot claim a completed repair");
   assertEquals(100,JdbcClient.create(workerSource()).sql("select value from admin_private.metric_cells where day='2020-06-12' and kind='case' and status='OPEN'").query(Long.class).single(),"partial delete rolls back on failure");
   owner("drop trigger fixture_reject_publication on admin_private.metric_cells;drop function recovery_private.fixture_reject_publication();");
   worker.fail(UUID.randomUUID(),run);assertEquals("BATCH_FAILED",worker.state(run).get("error_code"));
   worker.restart(UUID.randomUUID(),run);assertNull(worker.state(run).get("error_code"));
   worker.step(UUID.randomUUID(),run,500);assertEquals("READY",worker.state(run).get("state"));
   var repaired=worker.publish(UUID.randomUUID(),run);assertEquals("COMPLETED",repaired.get("state"));assertEquals(1,count(repaired,"differences"));assertEquals(1,count(repaired,"repaired_cells"));
   UUID clean=UUID.randomUUID();worker.start(UUID.randomUUID(),clean,"operations",bucket("case",day),false,500);worker.step(UUID.randomUUID(),clean,500);
   assertEquals(0,count(worker.publish(UUID.randomUUID(),clean),"differences"),"repeat repair must not double count");
   assertThrows(IllegalArgumentException.class,()->worker.step(UUID.randomUUID(),clean,501));
  } finally {owner("drop trigger if exists fixture_reject_publication on admin_private.metric_cells;drop function if exists recovery_private.fixture_reject_publication();delete from admin_private.ops_records where id='"+source+"';");disableWorker();}
 }
 @Test void deletionDuringStagingInvalidatesPublicationAndRestartCannotResurrectActivity() throws Exception {
  String subject="e".repeat(64),day="2020-06-13";UUID run=UUID.randomUUID();enableWorker();
  try {
   owner("insert into admin_private.activity_cells(subject_key,day,event_count) values('"+subject+"','"+day+"',1);");
   var worker=new ProjectionRecoveryWorker(workerSource());worker.start(UUID.randomUUID(),run,"daily",Map.of("day",day),false,500);worker.step(UUID.randomUUID(),run,500);
   assertEquals("READY",worker.state(run).get("state"));
   owner("delete from admin_private.activity_cells where subject_key='"+subject+"' and day='"+day+"';");
   var stale=worker.publish(UUID.randomUUID(),run);assertEquals("STALE",stale.get("state"));assertEquals("SOURCE_CHANGED",stale.get("error_code"));
   worker.restart(UUID.randomUUID(),run);worker.step(UUID.randomUUID(),run,500);var done=worker.publish(UUID.randomUUID(),run);assertEquals("COMPLETED",done.get("state"));assertEquals(0,count(done,"repaired_cells"));
   long remaining=JdbcClient.create(workerSource()).sql("select coalesce(sum(value),0) from admin_private.metric_cells where day='2020-06-13' and kind='engagement'").query(Long.class).single();assertEquals(0,remaining,"withdrawn/deleted contribution must not be restored from stale staging");
  } finally {owner("delete from admin_private.activity_cells where subject_key='"+subject+"' and day='"+day+"';");disableWorker();}
 }

 @Test void realConsentWithdrawalInvalidatesStagedActivityWithoutResurrection() throws Exception {
  UUID actor=UUID.randomUUID(),run=UUID.randomUUID();String day=java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();enableWorker();
  owner("insert into auth.users(id) values('"+actor+"');");
  try {
   var optIn=new com.castly.engagement.EngagementService.Preferences("UTC",22,8,false,false,false,false,false,false,false,true);
   var optOut=new com.castly.engagement.EngagementService.Preferences("UTC",22,8,false,false,false,false,false,false,false,false);
   engagement.preferences(actor,optIn);
   data.as(actor,db->db.sql("select engagement_private.record_event('search')").query().singleRow());
   var worker=new ProjectionRecoveryWorker(workerSource());
   var raw=JdbcClient.create(workerSource());
   assertEquals(1,raw.sql("select count(*) from admin_private.activity_cells where subject_key=:s and day=:day::date").param("s",phase6.subject(actor)).param("day",day).query(Long.class).single());
   worker.start(UUID.randomUUID(),run,"daily",Map.of("day",day),false,500);worker.step(UUID.randomUUID(),run,500);assertEquals("READY",worker.state(run).get("state"));
   engagement.preferences(actor,optOut);
   assertEquals(0,raw.sql("select count(*) from admin_private.activity_cells where subject_key=:s").param("s",phase6.subject(actor)).query(Long.class).single(),"real consent withdrawal removes source contributions");
   var stale=worker.publish(UUID.randomUUID(),run);assertEquals("SOURCE_CHANGED",stale.get("error_code"));
   worker.restart(UUID.randomUUID(),run);worker.step(UUID.randomUUID(),run,500);assertEquals("COMPLETED",worker.publish(UUID.randomUUID(),run).get("state"));
   long expected=raw.sql("select count(*) from admin_private.activity_cells where day=:day::date").param("day",day).query(Long.class).single();
   long actual=raw.sql("select coalesce(sum(value),0) from admin_private.metric_cells where kind='engagement' and day=:day::date").param("day",day).query(Long.class).single();assertEquals(expected,actual,"withdrawn subject must never be restored by staged repair");
  } finally {
   // Production preference writes legitimately create non-cascading trust rate-limit facts.
   // Remove only this test-owned synthetic actor's fixture dependencies before its account.
   try {owner("delete from trust_private.rate_limits where user_id='"+actor+"';delete from auth.users where id='"+actor+"';");}
   finally {disableWorker();}
  }
 }
}
