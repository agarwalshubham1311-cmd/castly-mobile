package com.castly.retention;

import java.time.Instant;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Privacy-scoped metadata only; no artifact locations, keys, subject records, or manifests. */
@Service
public class RetentionArchiveStatus {
 @Value("${castly.retention.archive-worker-enabled:false}")private boolean enabled;
 @Value("${castly.retention.archive-policy-approved:false}")private boolean approved;
 private static Map<String,Object> row(Object...v){var r=new LinkedHashMap<String,Object>();for(int i=0;i<v.length;i+=2)r.put(v[i].toString(),v[i+1]);return r;}
 public Map<String,Object> report(JdbcClient db){
  if(!db.sql("select private.admin_permission('privacy.read')").query(Boolean.class).single())throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Privacy permission required");
  var policy=db.sql("select execution_approved from archive_private.policy_versions order by version desc limit 1").query(Boolean.class).single();
  var progress=db.sql("select scope,completed_batches,processed_rows,last_verified_at,unresolved_artifacts,updated_at from archive_private.progress order by scope").query().listOfRows();
  Map<String,Object> audit=progress.stream().filter(r->r.get("scope").equals("AUDIT_ARCHIVE")).findFirst().orElseThrow();
  Map<String,Object> retirement=progress.stream().filter(r->r.get("scope").equals("ANONYMOUS_RETIREMENT")).findFirst().orElseThrow();
  var health=db.sql("select code from archive_private.artifact_health order by checked_at desc limit 1").query(String.class).optional().orElse(null);
  return row("definition_version","retention.archive.v1","status",enabled&&approved&&policy?"REVIEWED_MANUAL_EXECUTION":"DISABLED","observed_at",Instant.now(),"worker_enabled",enabled,"policy_approved",approved&&policy,
   "scope","Read-only restricted preservation metadata; separate reviewed execution identity. No scheduled execution is installed.",
   "audit_archive",row("mode","ENCRYPTED_APPEND_ONLY_PRESERVATION","source_retirement_status","BLOCKED","source_retirement_reason","Original immutable audit guard rejects deletion. No source retirement is authorized or implemented; safe preservation never weakens the guard.","verified_batches",audit.get("completed_batches"),"last_verified_at",audit.get("last_verified_at"),"last_verification_code",health,"unresolved_artifacts",audit.get("unresolved_artifacts")),
   "anonymous_retirement",row("scope","Only nonpersonal operational scheduler-failure count cells","months",24,"retired_rows",retirement.get("processed_rows"),"completed_batches",retirement.get("completed_batches"),"linked_personal_analytics_excluded",true,"financial_business_records_excluded",true),
   "active_dataset_holds",db.sql("select count(*) from archive_private.dataset_holds h where not exists(select 1 from archive_private.hold_releases r where r.hold_id=h.id)").query(Long.class).single(),
   "runs",db.sql("select id,kind,status,dry_run,checked_rows,processed_rows,created_at,completed_at from archive_private.runs order by created_at desc,id limit 30").query().listOfRows(),
   "limitations",List.of("Source audit retirement after three years remains blocked pending an approved integrity-preserving protocol.","Person-linked analytics, subscription lifecycle sources and financial business records are excluded from anonymous retirement.","Production policy activation requires legal/privacy approval; external durable encrypted storage and key custody require release review.","Verification records attest checked artifacts at an instant, not future availability. No cleanup success is inferred from an empty run list."));
 }
}
