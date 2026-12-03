package com.castly.admin;

import static com.castly.api.ActorDatabase.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Purpose-scoped source adapters. Returns canonical source references, never copied source bodies, private media or scores. */
@Service
public class InvestigationSources {
 public enum Kind {
  ACCESS_DENIAL("access-denials","audit.read","VERIFIED_OBSERVATION","An authorization/session/rate denial was recorded; it is not proof of compromise or misconduct."),
  BOOKING_MISCONDUCT("booking-misconduct","bookings.read","ALLEGATION","Recorded SAFETY_CONCERN cancellation reason: an allegation, not an established misconduct finding. Missing reporter identity is not reconstructed."),
  VERIFICATION_INCONSISTENCY("verification-inconsistencies","users.read","VERIFIED_OBSERVATION","Current public profile facts differ from an unexpired reviewed badge snapshot. This does not establish false identity or fraud."),
  BILLING_ANOMALY("billing-anomalies","finance.read","VERIFIED_OBSERVATION","Recorded processing failure history, current uncertain outcome or elapsed processing lease. This is not a financial loss, refund or entitlement decision."),
  ACCOUNT_COMPROMISE("account-compromise","accounts.read","ADMINISTRATIVE_FINDING","An existing account decision cites ACCOUNT_COMPROMISE. No owner self-report or independently confirmed compromise is inferred."),
  RESTRICTION_HISTORY("restriction-history","accounts.read","ADMINISTRATIVE_FINDING","Recorded administrative restriction decision; current effective access and appeals remain governed by M7.2.");
  public final String path,permission,classification,definition;
  Kind(String path,String permission,String classification,String definition){this.path=path;this.permission=permission;this.classification=classification;this.definition=definition;}
  public static Kind parse(String text){return Arrays.stream(values()).filter(k->k.path.equals(text)).findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unsupported investigation source"));}
 }
 public boolean permitted(JdbcClient db,Kind kind){
  boolean allowed=db.sql("select private.admin_permission(:permission)").param("permission",kind.permission).query(Boolean.class).single();
  return allowed&&(kind!=Kind.VERIFICATION_INCONSISTENCY||db.sql("select trust_private.is_reviewer('verification')").query(Boolean.class).single());
 }
 public void require(JdbcClient db,Kind kind){if(!permitted(db,kind))throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Source-specific permission and any original reviewer roster are required");}
 private Object reference(Kind kind,String value){
  try {
   if(kind==Kind.ACCESS_DENIAL){if(!value.matches("[0-9]{1,19}"))throw new IllegalArgumentException();long id=Long.parseLong(value);if(id<0)throw new IllegalArgumentException();return id;}
   if(!value.matches("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"))throw new IllegalArgumentException();return UUID.fromString(value);
  }catch(IllegalArgumentException error){throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid source cursor or reference");}
 }
 private List<Map<String,Object>> read(JdbcClient db,Kind kind,String after,String exact,UUID subject){
  String table=switch(kind){case ACCESS_DENIAL->"admin_private.audit";case BOOKING_MISCONDUCT->"marketplace_private.cancellation_reasons";case VERIFICATION_INCONSISTENCY->"admin_private.talent_summaries";case BILLING_ANOMALY->"billing_private.processing";default->"enforcement_private.decisions";};
  String id=switch(kind){case BOOKING_MISCONDUCT->"booking_id";case VERIFICATION_INCONSISTENCY->"user_id";default->"id";};
  String columns=switch(kind){
   case ACCESS_DENIAL->"id,actor_id,occurred_at";
   case BOOKING_MISCONDUCT->"booking_id,client_id,talent_id,actor_id,created_at";
   case VERIFICATION_INCONSISTENCY->"user_id,facts_digest";
   case BILLING_ANOMALY->"id,subject_user,state,outcome_code,updated_at,lease_until";
   default->"id,user_id,reason_code,state,notified_at";
  };
  String where=switch(kind){case ACCESS_DENIAL->"outcome='denied'";case BOOKING_MISCONDUCT->"code='SAFETY_CONCERN'";case ACCOUNT_COMPROMISE->"reason_code='ACCOUNT_COMPROMISE'";default->"true";};
  var params=new HashMap<String,Object>();params.put("permission",kind.permission);
  where+=" and private.admin_permission(:permission)";
  if(exact!=null){where+=" and "+id+"=:reference";params.put("reference",reference(kind,exact));}
  else {where+=" and "+id+">:after";params.put("after",reference(kind,after));}
  if(subject!=null){where+=" and "+switch(kind){case ACCESS_DENIAL->"actor_id=:subject";case BOOKING_MISCONDUCT->"(client_id=:subject or talent_id=:subject)";case BILLING_ANOMALY->"subject_user=:subject";default->"user_id=:subject";};params.put("subject",subject);}
  String query="with candidates as materialized(select "+columns+" from "+table+" where "+where+" order by "+id+" limit 1001) select ";
  query+=switch(kind){
   case ACCESS_DENIAL->"c.id::text as reference,c.actor_id as correlation,c.occurred_at as recorded_at,'RECORDED' as state,'PRIVILEGED_ACCESS_DENIED' as code,true as eligible from candidates c";
   case BOOKING_MISCONDUCT->"c.booking_id::text as reference,case when c.actor_id=c.client_id then c.talent_id when c.actor_id=c.talent_id then c.client_id end as correlation,c.created_at as recorded_at,'REPORTED_CONCERN' as state,'SAFETY_CANCELLATION' as code,true as eligible from candidates c";
   case VERIFICATION_INCONSISTENCY->"c.user_id::text as reference,c.user_id as correlation,null::timestamptz as recorded_at,'CURRENT_FACT_MISMATCH' as state,'APPROVED_PROFILE_FACTS_CHANGED' as code,coalesce(b.verified_until>statement_timestamp() and b.portfolio_reviewed and b.facts_digest<>c.facts_digest and trust_private.is_reviewer('verification'),false) as eligible from candidates c left join admin_private.badge_summaries b using(user_id)";
   case BILLING_ANOMALY->"c.id::text as reference,c.subject_user as correlation,case when c.state='STARTED' and c.lease_until<statement_timestamp() then c.lease_until else coalesce(f.occurred_at,c.updated_at) end as recorded_at,c.state,case when c.state='STARTED' and c.lease_until<statement_timestamp() then 'PROCESSING_LEASE_ELAPSED' when c.state in('RETRYABLE_FAILURE','TERMINAL_FAILURE','UNCERTAIN') then c.outcome_code else 'PRIOR_PROCESSING_FAILURE_RECORDED' end as code,(f.occurred_at is not null or c.state in('RETRYABLE_FAILURE','TERMINAL_FAILURE','UNCERTAIN') or(c.state='STARTED' and c.lease_until<statement_timestamp())) as eligible from candidates c left join lateral(select e.occurred_at from billing_private.processing_events e where e.operation_id=c.id and e.event in('RETRYABLE_FAILURE','TERMINAL_FAILURE','UNCERTAIN') order by e.occurred_at desc,e.id desc limit 1) f on true";
   default->"c.id::text as reference,c.user_id as correlation,c.notified_at as recorded_at,c.state,c.reason_code as code,true as eligible from candidates c";
  };
  query+=" order by "+switch(kind){case BOOKING_MISCONDUCT->"c.booking_id";case VERIFICATION_INCONSISTENCY->"c.user_id";default->"c.id";};
  return rows(db.sql(query).params(params));
 }
 private Map<String,Object> safe(Kind kind,Map<String,Object> raw){
  var result=new LinkedHashMap<String,Object>();for(String key:List.of("reference","code","state","recorded_at"))result.put(key,raw.get(key));
  result.put("source_kind",kind.path);result.put("classification",kind.classification);result.put("definition",kind.definition);
  result.put("time_status",raw.get("recorded_at")==null?"UNAVAILABLE_HISTORICAL_TIME":"RECORDED_SOURCE_TIME");return result;
 }
 public Map<String,Object> list(JdbcClient db,Kind kind,String after,int limit){
  require(db,kind);db.sql("select set_config('statement_timeout','2000',true)").query().singleRow();
  var found=read(db,kind,after,null,null);var items=new ArrayList<Map<String,Object>>();String cursor=null;boolean more=false;
  for(var row:found){if(Boolean.TRUE.equals(row.get("eligible"))){if(items.size()==limit){more=true;break;}items.add(safe(kind,row));}cursor=row.get("reference").toString();}
  if(found.size()==1001)more=true;
  var result=new LinkedHashMap<String,Object>();result.put("items",items);result.put("next_after",more?cursor:null);result.put("observed_at",java.time.Instant.now());result.put("source_kind",kind.path);result.put("definition",kind.definition);
  result.put("scope","At most 1001 authorized source candidates and 50 visible observations per page. Empty filtered pages can retain a cursor; no preview is a population total. Verification mismatch is a current observation with no reconstructed occurrence time. Source rows may change between pages.");return result;
 }
 private Map<String,Object> source(JdbcClient db,Kind kind,String ref){
  require(db,kind);db.sql("select set_config('statement_timeout','2000',true)").query().singleRow();var found=read(db,kind,null,ref,null);if(found.isEmpty()||!Boolean.TRUE.equals(found.getFirst().get("eligible")))throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Source observation not found");return found.getFirst();
 }
 public Map<String,Object> detail(JdbcClient db,Kind kind,String ref){
  var row=source(db,kind,ref);var result=new LinkedHashMap<String,Object>();result.put("record",safe(kind,row));result.put("observed_at",java.time.Instant.now());
  result.put("privacy","Minimized metadata only. No source bodies, confidential notes, private images, purchase tokens, extra subject identifiers beyond canonical source references, IP fingerprints or behavioral profiles. An observation or allegation is not an automated punishment.");
  String category=switch(kind){case BOOKING_MISCONDUCT->"booking";case VERIFICATION_INCONSISTENCY->"talent";case BILLING_ANOMALY->"billing";case ACCOUNT_COMPROMISE,RESTRICTION_HISTORY->"restriction";default->null;};
  result.put("related_cases",category==null?List.of():rows(db.sql("select id,category,status,priority,version,created_at from admin_private.support_cases where category=:category and resource_id=:id order by id limit 25").param("category",category).param("id",UUID.fromString(ref))));
  result.put("case_scope","At most 25 existing source-linked cases, independently filtered by their original RLS. Metadata links grant no access to notes, evidence or participant messages. No new case write or enforcement authority is added by this adapter.");
  result.put("timeline",switch(kind){
   case BILLING_ANOMALY->rows(db.sql("select event,code,occurred_at from billing_private.processing_events where operation_id=:id order by occurred_at desc,id desc limit 50").param("id",UUID.fromString(ref)));
   case BOOKING_MISCONDUCT->rows(db.sql("select status::text as event,'RECORDED_BOOKING_TRANSITION' as code,occurred_at from marketplace_private.booking_transitions where booking_id=:id order by id desc limit 50").param("id",UUID.fromString(ref)));
   case ACCOUNT_COMPROMISE,RESTRICTION_HISTORY->rows(db.sql("select operation as event,'RECORDED_ENFORCEMENT_COMMAND' as code,created_at as occurred_at from enforcement_private.events where resource_id=:id order by id desc limit 50").param("id",UUID.fromString(ref)));
   case ACCESS_DENIAL->List.of(Map.of("event","AUTHORIZATION_DENIED","code","RECORDED_AUTHORIZATION_DENIAL","occurred_at",row.get("recorded_at")));
   case VERIFICATION_INCONSISTENCY->List.of();
  });
  result.put("timeline_scope","Up to fifty original source transition records, not confidential notes or evidence. Missing or pre-installation history is unavailable and is never inferred from current state. A current verification mismatch has no reconstructed historical occurrence time. No source transition automatically establishes misconduct.");return result;
 }
 public Map<String,Object> related(JdbcClient db,Kind kind,String ref,Set<Kind> enabled){
  var row=source(db,kind,ref);Object raw=row.get("correlation");if(raw==null)return Map.of("status","UNAVAILABLE","reason","The source did not record a reliable correlation subject","groups",List.of());
  UUID subject=UUID.fromString(raw.toString());var groups=new ArrayList<Map<String,Object>>();
  for(Kind candidate:Kind.values()){
   if(!enabled.contains(candidate)||!permitted(db,candidate))continue;
   String start=candidate==Kind.ACCESS_DENIAL?"0":"00000000-0000-0000-0000-000000000000";
   var matches=read(db,candidate,start,null,subject);var safe=new ArrayList<Map<String,Object>>();
   for(var match:matches)if(Boolean.TRUE.equals(match.get("eligible"))&&safe.size()<5)safe.add(safe(candidate,match));
   groups.add(Map.of("source_kind",candidate.path,"items",safe,"scope","Up to five visible source observations from at most 1001 indexed candidates; independently reauthorized per source. Neither a complete account timeline nor a source total."));
  }
  return Map.of("status","AVAILABLE","groups",groups,"timeline",timeline(groups),"timeline_scope","At most five visible observations per authorized adapter, merged by recorded UTC time; unknown historical times are kept separate. Duplicate views of the same enforcement decision are one event with source aliases. This bounded view is not a complete account history.","definition","Correlation is an exact recorded participant/subject relationship, never inferred identity, a fraud score or proof that different allegations are true. Denied/disabled source groups and additional correlation subject identifiers are not returned. Adapter groups may observe different committed instants; temporal proximity does not establish causation.");
 }
 @SuppressWarnings("unchecked") static List<Map<String,Object>> timeline(List<Map<String,Object>> groups){
  var unique=new LinkedHashMap<String,Map<String,Object>>();
  for(var group:groups)for(var row:(List<Map<String,Object>>)group.get("items")){
   String kind=row.get("source_kind").toString();String family=Set.of("account-compromise","restriction-history").contains(kind)?"enforcement-decision":kind;
   String key=family+":"+row.get("reference");var existing=unique.get(key);
   if(existing==null){existing=new LinkedHashMap<>(row);existing.put("source_aliases",new ArrayList<>(List.of(kind)));unique.put(key,existing);}
   else {var aliases=(List<String>)existing.get("source_aliases");if(!aliases.contains(kind))aliases.add(kind);}
  }
  var result=new ArrayList<>(unique.values());result.sort(Comparator.<Map<String,Object>,java.time.Instant>comparing(row->row.get("recorded_at")==null?java.time.Instant.MIN:java.time.Instant.parse(row.get("recorded_at").toString())).reversed().thenComparing(row->row.get("source_kind")+":"+row.get("reference")));return result;
 }

}
