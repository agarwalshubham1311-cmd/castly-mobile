package com.castly.admin;
import static com.castly.api.ActorDatabase.*;
import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Suppressed operational timing aggregates; private source identifiers never cross this boundary. */
@Service
public class LifecycleAnalytics {
 public record Metric(String status,Object value,String definition,String reason) {}
 public static final List<String> KINDS=List.of("verification","moderation","dispute","support","investigation","appeal");
 private final boolean enabled;
 public LifecycleAnalytics(@Value("${castly.admin.lifecycle-analytics-enabled:false}") boolean enabled){this.enabled=enabled;}
 public boolean enabled(){return enabled;}
 private static long n(Map<String,Object> row,String key){Object value=row.get(key);return value==null?0:((Number)value).longValue();}
 private static BigDecimal decimal(Map<String,Object> row,String key){Object value=row.get(key);return value==null?BigDecimal.ZERO:new BigDecimal(value.toString());}
 static Metric unavailable(String definition,String reason){return new Metric("UNAVAILABLE",null,definition,reason);}
 static Metric count(long count,String definition){return count<5?new Metric("SUPPRESSED",null,definition,"Minimum cell five"):new Metric("AVAILABLE",count,definition,null);}
 static Metric sampleCount(long samples,long population,String definition){
  if(samples<5||(population-samples>0&&population-samples<5))return new Metric("SUPPRESSED",null,definition,"Samples and a nonempty complementary cell must each contain at least five records");
  return new Metric("AVAILABLE",samples,definition,null);
 }
 static Metric mean(long samples,long population,BigDecimal total,long unknown,String definition){
  if(samples==0)return unavailable(definition,unknown>0?"Actual historical timestamps are missing; no duration is inferred":"No eligible recorded timestamp sample in this current source state; open cases have no invented completion");
  Metric size=sampleCount(samples,population,definition);if(!size.status().equals("AVAILABLE"))return size;
  if(total.signum()<0||samples>population)return unavailable(definition,"Source timing projection is inconsistent; reviewed reconciliation required");
  return new Metric(unknown>0?"PARTIAL":"AVAILABLE",total.divide(BigDecimal.valueOf(samples),4,RoundingMode.HALF_EVEN),definition,unknown>0?"Known timestamp samples only; other retained records have incomplete history":null);
 }
 static Metric compliance(long met,long assessed,String definition){
  if(met<5||assessed-met<5)return new Metric("SUPPRESSED",null,definition,"Compliant and noncompliant outcome cells each require five records");
  return new Metric("AVAILABLE",BigDecimal.valueOf(met).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(assessed),4,RoundingMode.HALF_EVEN),definition,null);
 }
 public Map<String,Object> report(JdbcClient db,AnalyticsService.Period period,Collection<String> kinds,String state){
  if(!enabled)return Map.of("status","DISABLED","rows",List.of());
  if(kinds.isEmpty()||!KINDS.containsAll(kinds)||state==null||state.length()>40)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a reviewed lifecycle source and bounded state");
  db.sql("select set_config('statement_timeout','2000',true)").query().singleRow();
  var source=rows(db.sql("select day,kind,state,policy_version,sum(records) as records,sum(unknown_records) as unknown_records,sum(first_n) as first_n,sum(first_sum) as first_sum,sum(resolution_n) as resolution_n,sum(resolution_sum) as resolution_sum,sum(first_assessed) as first_assessed,sum(first_met) as first_met,sum(resolution_assessed) as resolution_assessed,sum(resolution_met) as resolution_met,max(updated_at) as updated_at from lifecycle_private.cells where day between :from and :until and kind in(:kinds) and (:state='' or state=:state) group by day,kind,state,policy_version having sum(records)>0 order by day,kind,state,policy_version limit 1001").param("from",period.from()).param("until",period.until()).param("kinds",kinds).param("state",state));
  if(source.size()>1000)throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Too many lifecycle cohorts; narrow the UTC window or dedicated source report");
  var result=new ArrayList<Map<String,Object>>();
  for(var row:source){String kind=row.get("kind").toString();long records=n(row,"records"),unknown=n(row,"unknown_records"),first=n(row,"first_n"),resolved=n(row,"resolution_n");var metrics=new LinkedHashMap<String,Metric>();
   String firstDefinition=switch(kind){case "dispute"->"Mean seconds from original filing to actual recorded FIRST resolution, including cases currently appealed/open; not final resolution";case "support"->"Mean seconds from case creation to actual first staff support-channel reply; resolution without a reply is not a response";default->"A first-response duration is not defined for this source";};
   String resolutionDefinition=switch(kind){case "verification"->"Mean seconds from CURRENT revision submission to its recorded VERIFIED/REJECTED decision; not request volume or unique verified talent";case "moderation"->"Mean seconds from allegation creation to the recorded moderation action for currently resolved reports";case "dispute"->"Mean seconds from original filing to the actual FINAL_RESOLVED decision for currently final-resolved cases; first resolution is separate";case "appeal"->"Mean seconds from actual review-cycle submission to recorded terminal outcome, grouped by outcome; withdrawals are separate, reopening creates a new review cycle and preserves completed history";default->"Mean active seconds for currently RESOLVED/CLOSED cases, subtracting only recorded genuine information-request pauses; reopening preserves original elapsed time and breaches";};
   metrics.put("records",count(records,kind.equals("appeal")?"Appeal REVIEW CYCLES in actual submission UTC cohorts, grouped by recorded outcome; reopened cycles are not unique appeals or people":"Retained source records in this creation/submission UTC cohort, observed CURRENT state; not unique people"));
   metrics.put("unknown_history",count(unknown,"Records with incomplete historical timestamp/clock evidence; not counted as zero-duration cases"));
   if(Set.of("support","dispute").contains(kind)){
    metrics.put("first_samples",sampleCount(first,records,"Records with an actual eligible first-reply/first-resolution timestamp"));metrics.put("mean_first_seconds",mean(first,records,decimal(row,"first_sum"),unknown,firstDefinition));
   }else{metrics.put("first_samples",unavailable("Eligible first-response sample count","Not applicable to this source"));metrics.put("mean_first_seconds",unavailable(firstDefinition,"Not applicable to this source"));}
   metrics.put("resolution_samples",sampleCount(resolved,records,"Records with an actual eligible decision/completed-resolution timestamp; open cases have no invented endpoint"));metrics.put("mean_resolution_seconds",mean(resolved,records,decimal(row,"resolution_sum"),unknown,resolutionDefinition));
   metrics.put("first_sla_assessed",kind.equals("support")?sampleCount(n(row,"first_assessed"),records,"Records with a known original-clock first-response outcome: actual reply or persisted breach; unresolved/unobserved outcomes excluded"):unavailable("Assessed first-response outcomes","No approved first-response SLA for this source"));
   metrics.put("resolution_sla_assessed",Set.of("support","investigation","appeal").contains(kind)?sampleCount(n(row,"resolution_assessed"),records,kind.equals("appeal")?"Adjudicated appeal review cycles with actual completion and original stored due_at; withdrawals and pending reviews excluded":"Records with a known original-clock resolution outcome: completed active duration or persisted breach; not all pending cases"):unavailable("Assessed resolution outcomes","No approved source SLA is invented"));
   metrics.put("first_sla_percent",kind.equals("support")?compliance(n(row,"first_met"),n(row,"first_assessed"),"Known first-response outcomes meeting the recorded versioned target / assessed actual replies OR persisted breaches ×100; not all pending cases"):unavailable("First-response SLA compliance","No approved first-response SLA for this source"));
   metrics.put("resolution_sla_percent",Set.of("support","investigation","appeal").contains(kind)?compliance(n(row,"resolution_met"),n(row,"resolution_assessed"),kind.equals("appeal")?"Recorded UPHELD/MODIFIED/OVERTURNED review cycles completed by their original due_at / adjudicated review cycles with actual endpoint ×100; pending and withdrawn cycles excluded":"Known active-resolution outcomes meeting the recorded versioned target / assessed completed durations OR persisted breaches ×100; pending unobserved outcomes excluded"):unavailable("Resolution SLA compliance","No approved contractual/source SLA is invented"));
   result.add(Map.of("day",row.get("day"),"kind",kind,"state",row.get("state"),"policy_version",row.get("policy_version"),"coverage",unknown>0?"INCOMPLETE_HISTORY":"RECORDED_FACTS","metrics",metrics,"source_updated_at",row.get("updated_at")));
  }
  var report=new LinkedHashMap<String,Object>(Map.of("definition_version","operational.lifecycle-timing.v1","status",result.isEmpty()?"EMPTY":"AVAILABLE_WITH_SOURCE_LIMITATIONS","period",period,"rows",result,"observed_at",Instant.now(),"scope","Current-state creation/submission cohorts, not arbitrary period totals or historical backlog snapshots. Financial-domain billing/subscription cases excluded. Actual retained timestamps only; means use total seconds / total eligible samples across shards, never an average of means.","privacy","Minimum five samples; a nonempty complementary sample cell below five is suppressed. SLA rates require five compliant and five noncompliant outcomes. No case IDs, actors, statements, notes, messages, evidence or reviewer documents.","provenance","Source-only transactional lifecycle projection, actual revision/decision timestamps and original versioned support clocks. Unknown historical pairs remain unavailable; unresolved cases do not receive the current timestamp as a resolution."));
  if(kinds.contains("appeal"))report.put("overdue_appeals",overdue(db,period,state));
  return report;
 }
 /** A completed-day point is observable only after the prospective capture boundary. */
 static boolean observableDay(LocalDate day,Instant capture,Instant now){
  Instant end=day.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
  return !end.isAfter(now)&&!end.minusSeconds(1).isBefore(capture);
 }
 private Map<String,Object> overdue(JdbcClient db,AnalyticsService.Period period,String state){
  Instant observed=Instant.now();
  Instant capture=db.sql("select captured_from from lifecycle_private.appeal_definition where id").query(OffsetDateTime.class).single().toInstant();
  var points=new ArrayList<Map<String,Object>>();
  for(LocalDate day=period.from();!day.isAfter(period.until());day=day.plusDays(1)){
   Metric value;
   if(!state.isEmpty())value=unavailable("Active overdue appeal review cycles at completed UTC-day end","Historical backlog is an unfiltered population; outcome-state filters cannot be applied to historical points");
   else if(!observableDay(day,capture,observed))value=unavailable("Active overdue appeal review cycles at completed UTC-day end","Prospective coverage began after this snapshot or the UTC day is not complete; historical backlog is not inferred");
   else {Instant cutoff=day.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC).minusSeconds(1);long total=db.sql("select lifecycle_private.appeal_overdue_count(:at)").param("at",OffsetDateTime.ofInstant(cutoff,ZoneOffset.UTC)).query(Long.class).single();value=total<0?unavailable("Overdue appeal review cycles","Projection inconsistency; reviewed reconciliation required"):count(total,"Active appeal review cycles with original due_at passed at completed UTC-day end; separate from unique submitted-appeal inventory");}
   points.add(Map.of("day",day,"metric",value));
  }
  return Map.of("status",state.isEmpty()?"PROSPECTIVE_COVERAGE":"UNAVAILABLE","coverage_started_at",capture,"scope","Completed UTC-day end snapshots of active overdue appeal review cycles; no subject identifiers or inferred historical backlog","precision","One-second observation boundary; transitions rounded up to the next epoch second; today's incomplete day excluded","rows",points,"observed_at",observed);
 }

}
