package com.castly;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.castly.retention.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class RetentionArchiveApiTest extends M734TestSupport {
 @TempDir Path directory;
 private JdbcClient workerDb(){return JdbcClient.create(workerSource());}
 private DriverManagerDataSource workerSource(){return new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:55432/castly_spring_test","castly_archive_worker","archive-local-test-only");}
 @Test void encryptedArchiveResumesAfterStoreFailureAndRecordsTamperingWithoutAuditMutation()throws Exception {
  owner("alter role castly_archive_worker login password 'archive-local-test-only'; insert into archive_private.policy_versions(version,anonymous_months,audit_years,execution_approved,definition) select coalesce(max(version),0)+1,24,3,true,'Disposable integration approval only' from archive_private.policy_versions;");
  try {
  login(31); // Real administrative authentication creates immutable audit source facts.
  var store=new EncryptedFileArchiveStore(directory,new byte[32]);var worker=new ArchiveMaintenanceWorker(workerSource(),store,true);
  var id=UUID.randomUUID();
  var failing=new ArchiveEnvelopeStore(){public byte[] putIfAbsent(UUID key,byte[] plain)throws IOException{throw new IOException("Synthetic unavailable private store");}public byte[] read(UUID key)throws IOException{return store.read(key);}public byte[] decrypt(UUID key,byte[] bytes)throws IOException{return store.decrypt(key,bytes);}};
  assertThrows(IOException.class,()->new ArchiveMaintenanceWorker(workerSource(),failing,true).archive(id,500,false));
  assertEquals("MANIFEST_READY",workerDb().sql("select status from archive_private.runs where id=:id").param("id",id).query(String.class).single());
  assertEquals(0L,workerDb().sql("select audit_after from archive_private.progress where scope='AUDIT_ARCHIVE'").query(Long.class).single());
  var result=worker.archive(id,500,false);assertEquals("VERIFIED",result.get("status"));
  assertEquals("VERIFIED",worker.verify(id));
  assertEquals(1L,workerDb().sql("select completed_batches from archive_private.progress where scope='AUDIT_ARCHIVE'").query(Long.class).single());
  assertThrows(IllegalArgumentException.class,()->worker.archive(id,499,false));
  byte[] bytes=Files.readAllBytes(directory.resolve(id+".castly-aesgcm"));bytes[bytes.length-1]^=1;Files.write(directory.resolve(id+".castly-aesgcm"),bytes);
  assertEquals("INTEGRITY_FAILURE",worker.verify(id));assertEquals("INTEGRITY_FAILURE",worker.verify(id));
  assertEquals(1L,workerDb().sql("select unresolved_artifacts from archive_private.progress where scope='AUDIT_ARCHIVE'").query(Long.class).single());
  Files.delete(directory.resolve(id+".castly-aesgcm"));assertEquals("MISSING",worker.verify(id));
  assertEquals(1L,workerDb().sql("select unresolved_artifacts from archive_private.progress where scope='AUDIT_ARCHIVE'").query(Long.class).single());
  assertThrows(org.springframework.dao.DataAccessException.class,()->workerDb().sql("delete from admin_private.audit").update());
  assertEquals(0,workerDb().sql("update archive_private.runs set processed_rows=0 where id=:id").param("id",id).update());
  var privacySession=login(31);var response=object(api("GET","/operations/archive-status",31,privacySession,null).andExpect(status().isOk()));
  assertEquals("DISABLED",response.get("status"));assertEquals(false,response.get("worker_enabled"));
  assertEquals("BLOCKED",((Map<?,?>)response.get("audit_archive")).get("source_retirement_status"));
  var analystSession=login(34);api("GET","/operations/archive-status",34,analystSession,null).andExpect(status().isForbidden());
  owner("grant temporary on database castly_spring_test to castly_archive_worker;");
  assertThrows(SecurityException.class,()->worker.archive(UUID.randomUUID(),1,false));
  // Recheck every command; a later role escalation must never inherit old trust.
  // Disable login after test. No worker is scheduled and no external network is used.
  } finally {owner("revoke temporary on database castly_spring_test from castly_archive_worker; alter role castly_archive_worker nologin;");}
 }
 @Test void readOnlyArchiveStatusRequiresAdministrativeSessionAndPrivacyPermission()throws Exception {
  api("GET","/operations/archive-status",0,null,null).andExpect(status().isUnauthorized());
  api("GET","/operations/archive-status",31,null,null).andExpect(status().isBadRequest());
  api("GET","/operations/archive-status",31,UUID.randomUUID().toString(),null).andExpect(status().isForbidden());
  var session=login(31);api("GET","/operations/archive-status",31,session,null).andExpect(status().isOk());
  var analyst=login(34);api("GET","/operations/archive-status",34,analyst,null).andExpect(status().isForbidden());
  var operations=login(36);api("GET","/operations/archive-status",36,operations,null).andExpect(status().isOk());
 }
}
