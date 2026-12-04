package com.castly.retention;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.sql.*;
import java.util.*;
import javax.sql.DataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** Explicit local/maintenance entry point only. No scheduler, web mutation route, or implicit execution. */
public final class ArchiveMaintenanceWorker {
 private final DataSource source;private final ArchiveEnvelopeStore store;private final boolean reviewed;
 public ArchiveMaintenanceWorker(DataSource source,ArchiveEnvelopeStore store,boolean reviewed){this.source=source;this.store=store;this.reviewed=reviewed;}
 @FunctionalInterface private interface Work<T>{T run(JdbcClient db)throws Exception;}
 private <T>T transaction(Work<T> work)throws Exception {
  try(Connection connection=source.getConnection()){
   connection.setAutoCommit(false);
   try{
    JdbcClient db=JdbcClient.create(new SingleConnectionDataSource(connection,true));
    if(!db.sql("select current_user='castly_archive_worker' and exists(select 1 from pg_roles where rolname=current_user and not rolsuper and not rolbypassrls and not rolcreatedb and not rolcreaterole and not rolreplication and not rolinherit) and not exists(select 1 from pg_auth_members where member=(select oid from pg_roles where rolname=current_user)) and not has_database_privilege(current_database(),'TEMPORARY') and not has_database_privilege(current_database(),'CREATE') and not exists(select 1 from pg_namespace where has_schema_privilege(oid,'CREATE')) and not exists(select 1 from pg_class where relowner=(select oid from pg_roles where rolname=current_user)) and not exists(select 1 from pg_proc where proowner=(select oid from pg_roles where rolname=current_user))").query(Boolean.class).single())throw new SecurityException("Reviewed least-privilege archive identity required");
    db.sql("select set_config('statement_timeout','5000',true)").query(String.class).single();
    T result=work.run(db);connection.commit();return result;
   }catch(Exception failure){connection.rollback();throw failure;}
  }
 }
 private Map<String,Object> command(UUID id,String kind,int rows,boolean dry)throws Exception{
  Objects.requireNonNull(id);if(rows<1||rows>500)throw new IllegalArgumentException("Choose a batch of 1–500 rows");
  if(!reviewed)return Map.of("id",id,"status","DISABLED");
  return transaction(db->{
   // One caller/key has one immutable intent. Retries cannot change dry-run into execution.
   db.sql("insert into archive_private.runs(id,kind,row_limit,dry_run) values(:id,:kind,:rows,:dry) on conflict(id) do nothing").param("id",id).param("kind",kind).param("rows",rows).param("dry",dry).update();
   Map<String,Object> run=db.sql("select * from archive_private.runs where id=:id").param("id",id).query().singleRow();
   if(!kind.equals(run.get("kind"))||rows!=((Number)run.get("row_limit")).intValue()||dry!=((Boolean)run.get("dry_run")))throw new IllegalArgumentException("Idempotency key already has another intent");return run;
  });
 }
 public Map<String,Object> retireAnonymous(UUID key,int rows,boolean dryRun)throws Exception{return command(key,"ANONYMOUS_RETIREMENT",rows,dryRun);}
 public Map<String,Object> archive(UUID key,int rows,boolean dryRun)throws Exception {
  Map<String,Object> run=command(key,"AUDIT_ARCHIVE",rows,dryRun);
  if(!"MANIFEST_READY".equals(run.get("status"))&&!"VERIFIED".equals(run.get("status")))return run;
  if("VERIFIED".equals(run.get("status"))){verify(key);return run;}
  byte[] plaintext=transaction(db->db.sql("select string_agg(archive_private.audit_canonical(a),E'\\n' order by a.id)||E'\\n' from archive_private.manifest_rows m join admin_private.audit a on a.id=m.audit_id where m.run_id=:id").param("id",key).query(String.class).single().getBytes(StandardCharsets.UTF_8));
  if(!digest(plaintext).equals(run.get("expected_plaintext_sha256")))throw new IOException("Archive source manifest changed");
  byte[] encrypted=store.putIfAbsent(key,plaintext);
  if(!Arrays.equals(plaintext,store.decrypt(key,encrypted)))throw new IOException("Existing archive envelope differs from manifest");
  verify(key);
  return transaction(db->db.sql("select * from archive_private.runs where id=:id").param("id",key).query().singleRow());
 }
 public String verify(UUID runId)throws Exception {
  if(!reviewed)return "DISABLED";
  String code="VERIFIED",plainHash=null,cipherHash=null;
  try{byte[] bytes=store.read(runId);cipherHash=digest(bytes);plainHash=digest(store.decrypt(runId,bytes));}
  catch(FileNotFoundException|java.nio.file.NoSuchFileException missing){code="MISSING";}
  catch(IOException integrity){code="INTEGRITY_FAILURE";}
  if("VERIFIED".equals(code)){
   Map<String,Object> proof=transaction(db->db.sql("select expected_plaintext_sha256,ciphertext_sha256,status from archive_private.runs where id=:id").param("id",runId).query().singleRow());
   if(!Objects.equals(plainHash,proof.get("expected_plaintext_sha256"))||("VERIFIED".equals(proof.get("status"))&&!Objects.equals(cipherHash,proof.get("ciphertext_sha256"))))code="INTEGRITY_FAILURE";
  }
  final String result=code,plain=plainHash,encrypted=cipherHash;
  transaction(db->{db.sql("insert into archive_private.verifications(run_id,code,plaintext_sha256,ciphertext_sha256) values(:id,:code,:plain,:encrypted)").param("id",runId).param("code",result).param("plain",plain).param("encrypted",encrypted).update();return null;});
  return result;
 }
 public static String digest(byte[] value){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value));}catch(NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}}
}
