package com.castly.admin;

import static com.castly.api.ActorDatabase.*;
import static com.castly.admin.ReportTemplateDefinitions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Dedicated schemas over minimized facts; no private records or financial estimates. */
@Service
public class ReportTemplates {
 @org.springframework.beans.factory.annotation.Autowired private LifecycleAnalytics lifecycle;
 @org.springframework.beans.factory.annotation.Autowired private SubscriptionLifecycleAnalytics subscriptions;
 @org.springframework.beans.factory.annotation.Autowired private com.castly.recovery.RecoveryStatus recovery;
 @org.springframework.beans.factory.annotation.Autowired private com.castly.retention.RetentionArchiveStatus archive;
 public record Filters(java.time.LocalDate from,java.time.LocalDate until,String status,String classification) {}
 private final ObjectMapper json;private final MarketplaceCohorts bookings;private final EngagementWindows engagement;private final RegistrationRetention retention;private final io.micrometer.core.instrument.MeterRegistry meters;
 public ReportTemplates(ObjectMapper json,MarketplaceCohorts bookings,EngagementWindows engagement,RegistrationRetention retention,io.micrometer.core.instrument.MeterRegistry meters){this.json=json;this.bookings=bookings;this.engagement=engagement;this.retention=retention;this.meters=meters;}
 private static ResponseStatusException budget(){return new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Dedicated report exceeds the 1000-row/240KB budget; narrow the period or applicable filter");}
 private Map<String,Object> bounded(Map<String,Object> result){try{if(json.writeValueAsBytes(result).length>240000)throw budget();return result;}catch(com.fasterxml.jackson.core.JsonProcessingException error){throw new IllegalStateException("Report serialization unavailable");}}
 private static Map<String,Object> row(Definition definition,Object... values){if(values.length!=definition.columns().size())throw new IllegalStateException("Report schema mismatch");var result=new LinkedHashMap<String,Object>();for(int i=0;i<values.length;i++)result.put(definition.columns().get(i).key(),values[i]);return result;}
 private static Map<String,Object> named(Definition d,Object... pairs){var result=new LinkedHashMap<String,Object>();for(var column:d.columns())result.put(column.key(),null);for(int i=0;i<pairs.length;i+=2){String key=pairs[i].toString();if(!result.containsKey(key))throw new IllegalStateException("Undeclared dedicated column");result.put(key,pairs[i+1]);}return result;}
 private static void add(List<Map<String,Object>> target,Map<String,Object> value){if(target.size()>=1000)throw budget();target.add(value);}
 private static String text(Object value){return value==null?"":value.toString();}
 private static String status(Filters filters){return filters.status()==null?"":filters.status().trim();}
 private static String classification(Filters filters){return filters.classification()==null?"":filters.classification().trim();}
 private AnalyticsService.Period validate(Definition definition,Filters filters){
  var period=new AnalyticsService.Period(filters.from(),filters.until());
  if(period.from().isBefore(LocalDate.of(1970,1,1)))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Report sources support UTC dates from 1970 through today");
  if(!status(filters).isEmpty()&&!definition.filters().contains("status")||!classification(filters).isEmpty()&&!definition.filters().contains("classification"))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Filter is not supported by this dedicated report");
  if(status(filters).length()>40||classification(filters).length()>30)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Report filter exceeds its bound");
  if(!classification(filters).isEmpty()&&!Set.of("PAID_VERIFIED","YEAR_ONE_PROMOTIONAL","COMPLIMENTARY","TRIAL","LEGACY","UNKNOWN").contains(classification(filters)))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unknown membership classification");return period;
 }
 private void cohorts(JdbcClient db,Definition d,AnalyticsService.Period p,Filters f,List<Map<String,Object>> out){
  var found=rows(db.sql("select day,kind,status,case when sum(value)>=5 then sum(value) else null end as value,sum(value)<5 as suppressed,max(updated_at) as source_updated_at from admin_private.metric_cells where day between :from and :until and kind in(:kinds) and (:status='' or status=:status) group by day,kind,status order by day,kind,status limit 1001").param("from",p.from()).param("until",p.until()).param("kinds",d.sourceKinds()).param("status",status(f)));
  if(found.size()>1000)throw budget();
  for(var source:found){String available=Boolean.TRUE.equals(source.get("suppressed"))?"SUPPRESSED":"AVAILABLE";
   if(d.sourceKinds().size()==1)add(out,named(d,d.columns().get(0).key(),source.get("day"),d.columns().get(1).key(),source.get("status"),d.columns().get(2).key(),source.get("value"),"availability",available,"suppressed",source.get("suppressed"),"source_updated_at",source.get("source_updated_at")));
   else add(out,named(d,"source_day",source.get("day"),"record_type","restriction".equals(source.get("kind"))?"DECISION":"APPEAL","current_outcome",source.get("status"),"records",source.get("value"),"availability",available,"suppressed",source.get("suppressed"),"source_updated_at",source.get("source_updated_at"),"record_scope","CURRENT_SOURCE_COUNT"));
  }
 }
 @SuppressWarnings("unchecked") private Map<String,Object> metric(Object value){return json.convertValue(value,Map.class);}
 @SuppressWarnings("unchecked") private void bookings(JdbcClient db,Definition d,AnalyticsService.Period p,List<Map<String,Object>> out){
  var source=bookings.report(db,p);var metrics=(Map<String,Object>)source.get("metrics");
  if("UNAVAILABLE".equals(source.get("status"))){add(out,row(d,p.from(),p.until(),"cohort","","","cohort_availability",null,"UNAVAILABLE","Requested booking cohort",source.get("reason")));return;}
  for(var item:metrics.entrySet()){var m=metric(item.getValue());add(out,row(d,p.from(),p.until(),"cohort","","",item.getKey(),m.get("value"),m.get("status"),m.get("definition"),m.get("reason")));}
  for(var dimension:(List<Map<String,Object>>)source.get("dimensions"))for(String name:List.of("requests","accepted","completed")){var m=metric(dimension.get(name));add(out,row(d,p.from(),p.until(),"public_dimension",dimension.get("dimension"),dimension.get("label"),name,m.get("value"),m.get("status"),m.get("definition"),m.get("reason")));}
 }
 private void memberships(JdbcClient db,Definition d,AnalyticsService.Period p,Filters f,List<Map<String,Object>> out){
  if(Set.of("PAID_VERIFIED","TRIAL","COMPLIMENTARY").contains(classification(f))){add(out,named(d,"classification",classification(f),"current_grant_state","UNAVAILABLE","availability","UNAVAILABLE","suppressed",false,"record_type","GRANT_START_COHORT","definition","No verified adapter for this requested classification"));return;}
  var found=rows(db.sql("""
   with candidates as materialized(select grant_id,user_id,classification,starts_at,expires_at,revoked_at,observed_at
    from billing_private.membership_provenance where starts_at>=:from and starts_at<:until and(:classification='' or classification=:classification)
    order by starts_at,grant_id limit 100001),cells as(
    select (starts_at at time zone 'UTC')::date as day,classification,
     case when revoked_at is not null then 'REVOKED' when starts_at>statement_timestamp() then 'NOT_STARTED' when expires_at<=statement_timestamp() then 'EXPIRED' else 'ACTIVE' end as access_state,
     count(*) as grants,count(distinct user_id) as owners,max(observed_at) as updated_at from candidates group by 1,2,3)
   select *, (select count(*) from candidates) as read_count from cells order by day,classification,access_state limit 1001
   """).param("from",p.from().atStartOfDay().atOffset(ZoneOffset.UTC)).param("until",p.until().plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC)).param("classification",classification(f)));
  if(found.size()>1000||found.stream().anyMatch(r->((Number)r.get("read_count")).longValue()>100000))throw budget();
  for(var source:found){boolean suppressed=((Number)source.get("grants")).longValue()<5||((Number)source.get("owners")).longValue()<5;
   add(out,named(d,"grant_start_day",source.get("day"),"classification",source.get("classification"),"current_grant_state",source.get("access_state"),"membership_grants",suppressed?null:source.get("grants"),"availability",suppressed?"SUPPRESSED":"AVAILABLE","suppressed",suppressed,"source_updated_at",source.get("updated_at"),"record_type","GRANT_START_COHORT","metric","membership_grants","metric_value",suppressed?null:source.get("grants"),"definition","Grants starting in this UTC cohort, not distinct paid subscribers","source_provenance","Explicit membership source provenance"));
  }
 }
 @SuppressWarnings("unchecked") private void timing(JdbcClient db,Definition d,AnalyticsService.Period p,Filters f,List<Map<String,Object>> out){
  if(lifecycle==null||!lifecycle.enabled()){cohorts(db,d,p,f,out);return;}
  String kind=switch(d.id()){case "moderation-operations"->"moderation";case "support-operations"->"support";case "verification-operations"->"verification";default->"dispute";};
  var source=lifecycle.report(db,p,List.of(kind),status(f));
  for(var point:(List<Map<String,Object>>)source.get("rows")){
   var metrics=(Map<String,Object>)point.get("metrics");var count=metric(metrics.get("records"));var first=metric(metrics.get("mean_first_seconds"));var resolution=metric(metrics.get("mean_resolution_seconds"));var fs=metric(metrics.get("first_sla_percent"));var rs=metric(metrics.get("resolution_sla_percent"));
   String available="SUPPRESSED".equals(count.get("status"))?"SUPPRESSED":Set.of("UNAVAILABLE","PARTIAL").contains(text(resolution.get("status")))?"PARTIAL":"AVAILABLE";
   add(out,named(d,d.columns().get(0).key(),point.get("day"),d.columns().get(1).key(),point.get("state"),d.columns().get(2).key(),count.get("value"),"availability",available,"suppressed","SUPPRESSED".equals(count.get("status")),"source_updated_at",point.get("source_updated_at"),"first_timing_samples",metric(metrics.get("first_samples")).get("value"),"mean_first_seconds",first.get("value"),"first_timing_status",first.get("status"),"resolution_samples",metric(metrics.get("resolution_samples")).get("value"),"mean_resolution_seconds",resolution.get("value"),"resolution_timing_status",resolution.get("status"),"first_sla_percent",fs.get("value"),"first_sla_status",fs.get("status"),"resolution_sla_percent",rs.get("value"),"resolution_sla_status",rs.get("status"),"clock_policy_version",point.get("policy_version"),"history_coverage",point.get("coverage")));
  }
 }
 @SuppressWarnings("unchecked") private void appealTiming(JdbcClient db,Definition d,AnalyticsService.Period p,Filters f,List<Map<String,Object>> out){
  if(lifecycle==null||!lifecycle.enabled()||!LifecycleAnalytics.KINDS.contains("appeal"))return;
  var source=lifecycle.report(db,p,List.of("appeal"),status(f));for(var point:(List<Map<String,Object>>)source.get("rows")){var m=(Map<String,Object>)point.get("metrics");var resolution=metric(m.get("mean_resolution_seconds"));add(out,named(d,"source_day",point.get("day"),"record_type","APPEAL_REVIEW_TIMING","current_outcome",point.get("state"),"availability",resolution.get("status"),"suppressed","SUPPRESSED".equals(resolution.get("status")),"source_updated_at",point.get("source_updated_at"),"record_scope","REVIEW_CYCLE_COHORT_NOT_UNIQUE_APPEALS","timing_samples",metric(m.get("resolution_samples")).get("value"),"mean_resolution_seconds",resolution.get("value"),"resolution_timing_status",resolution.get("status"),"history_coverage",point.get("coverage")));}
 }
 @SuppressWarnings("unchecked") private void subscriptionSupplement(JdbcClient db,Definition d,AnalyticsService.Period p,Filters f,List<Map<String,Object>> out){
  if(subscriptions==null||!subscriptions.enabled()||Set.of("PAID_VERIFIED","TRIAL","COMPLIMENTARY").contains(classification(f)))return;
  var source=subscriptions.report(db,p);String provenance=text(source.get("provenance"));
  if(classification(f).isEmpty())for(var entry:((Map<String,Object>)source.getOrDefault("metrics",Map.of())).entrySet()){var m=metric(entry.getValue());add(out,named(d,"record_type","LIFECYCLE_METRIC","cohort_day",p.from()+".."+p.until(),"metric",entry.getKey(),"metric_value",m.get("value"),"availability",m.get("status"),"suppressed","SUPPRESSED".equals(m.get("status")),"definition",m.get("definition"),"source_provenance",provenance));}
  for(var point:(List<Map<String,Object>>)source.getOrDefault("cohorts",List.of())){
   if(!classification(f).isEmpty()&&!classification(f).equals(point.get("classification")))continue;
   for(String field:List.of("grants","owners"))add(out,named(d,"record_type","OBSERVED_LIFECYCLE_COHORT","cohort_day",point.get("day"),"event",point.get("event"),"classification",point.get("classification"),"metric",field,"metric_value",point.get(field),"availability",point.get("availability"),"suppressed","SUPPRESSED".equals(point.get("availability")),"definition",point.get("definition"),"source_provenance",provenance));
  }
  if(classification(f).isEmpty()){
   for(var point:(List<Map<String,Object>>)source.getOrDefault("access_trends",List.of()))add(out,named(d,"record_type","OBSERVED_ACCESS_STOCK","cohort_day",point.get("day"),"metric","distinct_access_owners","metric_value",point.get("owners"),"availability",point.get("availability"),"definition",point.get("definition"),"source_provenance",provenance));
   for(var point:(List<Map<String,Object>>)source.getOrDefault("retention_cohorts",List.of()))add(out,named(d,"record_type","PROSPECTIVE_ACCESS_RETENTION_COHORT","cohort_day",point.get("day"),"metric","access_retention_percent","metric_value",point.get("retention_percent"),"availability",point.get("availability"),"definition",point.get("definition"),"source_provenance",provenance));
  }
 }
 private static final Map<String,String> FORMULAS=Map.of(
  "mrr","Verified active recurring pretax monthly contract price, or verified annual price /12; separate ISO currencies",
  "arr","Unrounded normalized MRR ×12; not recognized annual sales",
  "arppu","Unrounded MRR / distinct verified active recurring payer accounts; no zero denominator",
  "gross_verified_sales","Sum of verified pretax sales in the verified transaction cohort; excludes booking value",
  "verified_refunds","Verified pretax refunds attributable to the supplied verified financial cohort",
  "net_sales","Gross verified pretax sales minus verified pretax refunds, in the same currency/cohort",
  "verified_taxes","Sum of actual verified tax components; excluded from pretax revenue",
  "fees","Sum of separately verified provider fee components; no assumed commission",
  "settlement","Sum of actual verified settlements; never inferred from sales minus fees");
 private void financial(Definition d,List<Map<String,Object>> out){
  for(String name:new TreeSet<>(FORMULAS.keySet()))add(out,row(d,name,null,null,"UNAVAILABLE",FORMULAS.get(name),"Verified actual amount/currency/lifecycle/refund/tax/fee/settlement source adapters are absent. Unknown is not zero.","Actual source facts absent. Exact synthetic formula tests are not actual revenue data."));
 }
 @SuppressWarnings("unchecked") private void engagement(Definition d,Map<String,Object> source,String population,List<Map<String,Object>> out){
  var converted=(Map<String,Object>)json.convertValue(source,Map.class);var series=(List<Map<String,Object>>)converted.getOrDefault("series",List.of());
  if(series.isEmpty()){add(out,row(d,null,population,"coverage",null,"UNAVAILABLE","Eligible prospective and retained source coverage",converted.getOrDefault("reason",converted.getOrDefault("scope","No eligible source cohorts"))));return;}
  for(var point:series)for(var item:((Map<String,Object>)point.get("metrics")).entrySet()){var m=metric(item.getValue());add(out,row(d,point.get("day"),population,item.getKey(),m.get("value"),m.get("status"),m.get("definition"),m.get("reason")));}
 }
 private void health(JdbcClient db,Definition d,AnalyticsService.Period p,List<Map<String,Object>> out){
  Instant now=Instant.now();boolean current=p.until().equals(LocalDate.now(ZoneOffset.UTC));
  if(current){
   db.sql("select 1").query(Integer.class).single();
   add(out,row(d,now,"business_api_read","","UP","AVAILABLE","This authorized Spring read completed; not a cross-replica uptime guarantee","Current process/request observation"));
   add(out,row(d,now,"database_read","","UP","AVAILABLE","A restricted-role query completed; not a database-wide availability guarantee","Current business connection observation"));
   for(var source:rows(db.sql("select state,channel,value,updated_at from operations_private.queue_counts order by state,channel limit 32")))add(out,row(d,source.get("updated_at"),"retained_jobs_"+source.get("state"),source.get("channel"),source.get("value"),"AVAILABLE","Current retained job records by source state; not recipients or proof of delivery","Transactionally maintained cross-replica database counter"));
   if(recovery!=null){var observation=recovery.report(db);add(out,row(d,now,"projection_recovery_execution","",observation.get("execution"),"AVAILABLE","Fixed restricted maintenance execution mode, not proof of consistency",observation.get("definition_version")));}
   if(archive!=null&&db.sql("select private.admin_permission('privacy.read')").query(Boolean.class).single()){
    var observation=archive.report(db);add(out,row(d,now,"retention_archive_execution","",observation.get("status"),"AVAILABLE","Read-only policy and worker configuration; never proof of successful retirement",observation.get("definition_version")));
   }else add(out,row(d,now,"retention_archive_execution","",null,"UNAVAILABLE","Archive observations require independent privacy.read permission","No cross-purpose privacy disclosure"));
   long count=0,errors=0;double millis=0;
   for(var timer:meters.find("http.server.requests").timers()){count+=timer.count();millis+=timer.totalTime(java.util.concurrent.TimeUnit.MILLISECONDS);String code=timer.getId().getTag("status");if(code!=null&&code.startsWith("5"))errors+=timer.count();}
   add(out,row(d,now,"process_completed_requests","",count==0?null:count,count==0?"UNAVAILABLE":"AVAILABLE","Completed requests since this process started; excludes other replicas","Process-local Micrometer observations"));
   add(out,row(d,now,"process_server_errors","",count==0?null:errors,count==0?"UNAVAILABLE":"AVAILABLE","Completed 5xx responses since this process started; not cross-replica errors","Process-local Micrometer observations"));
   add(out,row(d,now,"process_mean_latency_ms","",count==0?null:millis/count,count==0?"UNAVAILABLE":"AVAILABLE","Mean completed request latency in milliseconds, not p95/p99 or an SLO","Process-local Micrometer observations"));
  }else add(out,row(d,null,"historical_health_snapshot","",null,"UNAVAILABLE","No historical queue/API/database health snapshot source is installed","Choose an end date of today for current observations; no past uptime inferred"));
  var failures=rows(db.sql("select day,operation,code,value,updated_at from operations_private.failure_counts where day between :from and :until order by day,operation,code limit 1001").param("from",p.from()).param("until",p.until()));
  if(failures.size()>1000)throw budget();
  for(var failure:failures)add(out,row(d,failure.get("day"),failure.get("operation")+"/"+failure.get("code"),"",failure.get("value"),"PARTIAL","Recorded durable failures only; database outage can prevent observation, so absence is not proof of zero failures","Sanitized source failure cells; updated "+failure.get("updated_at")));
  add(out,row(d,null,"cross_replica_http_slo","",null,"UNAVAILABLE","External/cross-replica latency, error, uptime and percentile certification is not installed","Production SLO certification remains Phase 8"));
 }
 public Map<String,Object> render(JdbcClient db,Definition d,Filters filters){
  var period=validate(d,filters);db.sql("select set_config('statement_timeout','2000',true)").query().singleRow();var out=new ArrayList<Map<String,Object>>();
  switch(d.mode()){
   case COHORT->cohorts(db,d,period,filters,out);
   case BOOKING->bookings(db,d,period,out);
   case MEMBERSHIP->{memberships(db,d,period,filters,out);subscriptionSupplement(db,d,period,filters,out);}
   case LIFECYCLE->timing(db,d,period,filters,out);
   case ENFORCEMENT->{cohorts(db,d,period,filters,out);appealTiming(db,d,period,filters,out);}
   case FINANCIAL->financial(d,out);
   case HEALTH->health(db,d,period,out);
   case ENGAGEMENT->{engagement(d,engagement.report(db,period),"qualifying_activity_windows",out);engagement(d,retention.report(db,period),"eligible_consented_registrations",out);}
  }
  boolean allUnavailable=!out.isEmpty()&&out.stream().allMatch(r->"UNAVAILABLE".equals(r.get("availability")));boolean partial=out.stream().anyMatch(r->Set.of("UNAVAILABLE","PARTIAL").contains(text(r.get("availability"))));boolean suppressed=out.stream().anyMatch(r->"SUPPRESSED".equals(r.get("availability")));
  var result=new LinkedHashMap<String,Object>();result.put("schema_version","castly.report-templates.v1");result.put("template",d);result.put("period",period);result.put("timezone","UTC");result.put("observed_at",Instant.now());result.put("status",out.isEmpty()?"EMPTY":allUnavailable?"UNAVAILABLE":partial?"PARTIAL":suppressed?"AVAILABLE_WITH_SUPPRESSION":"AVAILABLE");result.put("rows",out);
  result.put("privacy","Aggregate operational facts only. Person-related cells apply source-specific minimum-cell/complement suppression; grant cells additionally require five distinct owners. Operational queue/health counts are non-personal source metrics. No private messages, notes, identity documents, subject IDs or purchase tokens.");return bounded(result);
 }
 @SuppressWarnings("unchecked") public Map<String,Object> export(JdbcClient db,Definition d,Filters filters){
  var rendered=render(db,d,filters);var source=(List<Map<String,Object>>)rendered.get("rows");
  var keys=d.columns().stream().map(Column::key).toList();var csv=new StringBuilder(String.join(",",keys)+"\r\n");
  for(var item:source){var fields=keys.stream().map(key->AnalyticsService.csvCell(item.get(key))).toList();csv.append(String.join(",",fields)).append("\r\n");}
  if(csv.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8).length>220000)throw budget();
  var audit=one(db.sql("insert into admin_private.report_exports(report,from_day,until_day,row_count) values(:report,:from,:until,:rows) returning id,expires_at").param("report",d.id()).param("from",filters.from()).param("until",filters.until()).param("rows",source.size()));
  return bounded(Map.of("id",audit.get("id"),"expires_at",audit.get("expires_at"),"template_id",d.id(),"status",rendered.get("status"),"filename","castly-"+d.id()+"-"+filters.from()+".csv","csv",csv.toString(),"note","Immediate bounded download; source/read/export permission intersection and recent MFA. Audit is immutable. Downloaded copies cannot be remotely expired."));
 }
}
