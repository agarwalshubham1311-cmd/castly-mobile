package com.castly.admin;
import static com.castly.api.ActorDatabase.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController @Validated @RequestMapping("/api/v1/admin/operations/billing")
public class BillingOperationsController {
 private final AdminService admin;private final OperationsSettings operations;private final boolean enabled;
 public BillingOperationsController(AdminService admin,OperationsSettings operations,@Value("${castly.billing.operations-enabled:false}") boolean enabled){this.admin=admin;this.operations=operations;this.enabled=enabled;}
 private void require(){operations.require(operations.operations()&&enabled);}
 @GetMapping
 public Map<String,Object> directory(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,
  @RequestParam(defaultValue="") String state,@RequestParam(defaultValue="") String kind,
  @RequestParam(defaultValue="0") @Min(0) @Max(8760) int olderHours,@RequestParam(defaultValue="25") @Min(1) @Max(50) int limit,
  @RequestParam(required=false) Instant beforeAt,@RequestParam(required=false) UUID beforeId,HttpServletRequest request){
  require();if(!state.isEmpty()&&!Set.of("STARTED","SUCCEEDED","RETRYABLE_FAILURE","TERMINAL_FAILURE","UNCERTAIN").contains(state)||!kind.isEmpty()&&!Set.of("VERIFY","RTDN","RECONCILE").contains(kind)||(beforeAt==null)!=(beforeId==null))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose a supported billing filter and complete cursor");
  return admin.authorized(jwt,session,request,"finance.read","Review minimized billing processing metadata",false,db->{
   var params=new HashMap<String,Object>();params.put("limit",limit+1);params.put("hours",olderHours);
   String where=" where created_at<=statement_timestamp()-make_interval(hours=>:hours)";
   if(!state.isEmpty()){where+=" and state=:state";params.put("state",state);}if(!kind.isEmpty()){where+=" and kind=:kind";params.put("kind",kind);}
   if(beforeAt!=null){where+=" and (created_at,id)<(:before,:id)";params.put("before",beforeAt.atOffset(ZoneOffset.UTC));params.put("id",beforeId);}
   var found=rows(db.sql("select id,kind,state,outcome_code,attempts,revision,created_at,updated_at,lease_until,substring(provider_ref,1,12) as provider_reference,case when state='STARTED' and lease_until<statement_timestamp() then 'EXPIRED_LEASE_REQUIRES_REVIEW' else state end as observed_state from billing_private.processing"+where+" order by created_at desc,id desc limit :limit").params(params));
   boolean more=found.size()>limit;var items=new ArrayList<>(found.subList(0,Math.min(found.size(),limit)));var result=new LinkedHashMap<String,Object>();result.put("items",items);result.put("limit",limit);result.put("next_before_at",more?items.getLast().get("created_at"):null);result.put("next_before_id",more?items.getLast().get("id"):null);
   result.put("counters",rows(db.sql("select kind,state,sum(value) as value,max(updated_at) as updated_at from billing_private.processing_counts group by kind,state order by kind,state limit 15")));
   result.put("case_totals",rows(db.sql("select status,value,updated_at from admin_private.ops_totals where kind='billing_case' order by status limit 7")));
   var workload=new LinkedHashMap<String,Object>();for(String counter:List.of("overdue","unassigned","critical","unknown_history"))workload.put(counter,db.sql("select operations_private.prefix_count(:scope,statement_timestamp())").param("scope","billing."+counter).query(Long.class).single());result.put("case_workload",workload);result.put("issue_summary",issueSummary(db));
   result.put("counter_scope","Exact recorded processing-state totals, independent of this filtered preview. Expired STARTED leases are not silently counted as successful or confirmed failed. No membership or revenue inference.");
   result.put("age_scope","Age is elapsed time from operation creation, not the latest retry. UTC timestamps; no historical records before ledger installation are inferred.");return result;
  });
 }


 private Map<String,Object> issueSummary(org.springframework.jdbc.core.simple.JdbcClient db){
  var row=one(db.sql("""
   with candidates as materialized(select operation_id,opened_at,due_epoch from billing_private.issue_points where due_epoch is not null order by opened_at,operation_id limit 1001),
   oldest as(select operation_id,opened_at from candidates where due_epoch<=floor(extract(epoch from statement_timestamp())) order by opened_at,operation_id limit 1)
   select operations_private.prefix_count('billing_issue.unresolved',statement_timestamp()) as unresolved_total,
    (select operation_id from oldest) as oldest_operation,(select opened_at from oldest) as oldest_opened_at,
    case when (select opened_at from oldest)<=statement_timestamp() then extract(epoch from(statement_timestamp()-(select opened_at from oldest))) else null end as oldest_age_seconds,
    (select count(*) from candidates) as candidates_checked,statement_timestamp() as observed_at
   """));
  long count=((Number)row.get("unresolved_total")).longValue();row.put("oldest_status",count==0?"EMPTY":row.get("oldest_opened_at")==null?"UNAVAILABLE":row.get("oldest_age_seconds")==null?"UNAVAILABLE_CLOCK_ORDER":"AVAILABLE");
  row.put("scope","Exact unresolved operational-issue count from sharded time-prefix cells. A current-version administrative resolution is a reviewed finding, not provider recovery. A later source revision reopens a failed outcome. Active investigations remain unresolved even when source processing succeeds. Initial leases become issues only on expiry. Deadline precision can lag by less than one second.");
  row.put("oldest_scope","Oldest currently observed unresolved issue from at most 1001 indexed projection candidates; unavailable rather than inferred when not found in that bound. Opening time starts at first observed failure, lease expiry or active investigation; installation does not reconstruct historical failure or review times.");return row;
 }
 @GetMapping("/issues")
 public Map<String,Object> issues(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,
  @RequestParam(defaultValue="") String state,@RequestParam(defaultValue="") String kind,@RequestParam(defaultValue="0") @Min(0) @Max(8760) int olderHours,
  @RequestParam(required=false) @Min(0) Long afterEpoch,@RequestParam(required=false) Instant afterOpened,@RequestParam(required=false) UUID afterId,
  @RequestParam(defaultValue="25") @Min(1) @Max(50) int limit,HttpServletRequest request){
  require();if(!state.isEmpty()&&!Set.of("STARTED","SUCCEEDED","RETRYABLE_FAILURE","TERMINAL_FAILURE","UNCERTAIN").contains(state)||!kind.isEmpty()&&!Set.of("VERIFY","RTDN","RECONCILE").contains(kind))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unsupported issue filter");
  if((afterEpoch==null||afterOpened==null||afterId==null)&&!(afterEpoch==null&&afterOpened==null&&afterId==null))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Complete issue cursor required");
  long cursorEpoch=afterEpoch==null?-1:afterEpoch;Instant cursorOpened=afterOpened==null?Instant.EPOCH:afterOpened;UUID cursorId=afterId==null?new UUID(0,0):afterId;
  return admin.authorized(jwt,session,request,"finance.read","Review bounded unresolved billing issues",false,db->{
   db.sql("select set_config('statement_timeout','2000',true)").query().singleRow();
   var found=rows(db.sql("""
    with candidates as materialized(
     select operation_id,due_epoch,opened_at,active_case from billing_private.issue_points
     where due_epoch<=floor(extract(epoch from statement_timestamp())) and (due_epoch,opened_at,operation_id)>(:epoch,:opened,:id)
     order by due_epoch,opened_at,operation_id limit 1001
    ),qualified as materialized(
     select c.operation_id as id,c.due_epoch,c.opened_at,c.active_case,p.kind,p.state,p.outcome_code,p.attempts,p.revision,
      case when c.active_case is null then 'NEEDS_TRIAGE' else 'IN_REVIEW' end as review_state
     from candidates c join billing_private.processing p on p.id=c.operation_id
     where (:state='' or p.state=:state) and (:kind='' or p.kind=:kind) and c.opened_at<=statement_timestamp()-make_interval(hours=>:hours)
     order by c.due_epoch,c.opened_at,c.operation_id limit :limit
    ),meta as(select count(*) as scanned,(select due_epoch from candidates order by due_epoch desc,opened_at desc,operation_id desc limit 1) as scan_epoch,
     (select opened_at from candidates order by due_epoch desc,opened_at desc,operation_id desc limit 1) as scan_opened,
     (select operation_id from candidates order by due_epoch desc,opened_at desc,operation_id desc limit 1) as scan_id from candidates)
    select q.*,meta.* from meta left join qualified q on true order by q.due_epoch,q.opened_at,q.id
    """).param("epoch",cursorEpoch).param("opened",cursorOpened.atOffset(ZoneOffset.UTC)).param("id",cursorId).param("state",state).param("kind",kind).param("hours",olderHours).param("limit",limit+1));
   var meta=found.getFirst();var matching=new ArrayList<Map<String,Object>>();for(var row:found)if(row.get("id")!=null){var item=new LinkedHashMap<String,Object>();for(String field:List.of("id","due_epoch","opened_at","active_case","kind","state","outcome_code","attempts","revision","review_state"))item.put(field,row.get(field));matching.add(item);}
   boolean extra=matching.size()>limit;var items=new ArrayList<>(matching.subList(0,Math.min(limit,matching.size())));boolean more=extra||((Number)meta.get("scanned")).longValue()==1001;
   var result=new LinkedHashMap<String,Object>();result.put("items",items);result.put("summary",issueSummary(db));result.put("scanned",meta.get("scanned"));result.put("scan_scope","At most 1001 projection candidates per page. Kind/state/age filters are applied within this bounded scan; an empty page with a continuation cursor does not establish an empty filtered population.");
   result.put("next_after_epoch",more?(extra?items.getLast().get("due_epoch"):meta.get("scan_epoch")):null);result.put("next_after_opened",more?(extra?items.getLast().get("opened_at"):meta.get("scan_opened")):null);result.put("next_after_id",more?(extra?items.getLast().get("id"):meta.get("scan_id")):null);return result;
  });
 }
 @GetMapping("/memberships")
 public Map<String,Object> memberships(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,
  @RequestParam(defaultValue="") String classification,@RequestParam(defaultValue="00000000-0000-0000-0000-000000000000") UUID after,
  @RequestParam(defaultValue="25") @Min(1) @Max(50) int limit,HttpServletRequest request){
  require();if(!classification.isEmpty()&&!Set.of("PAID_VERIFIED","YEAR_ONE_PROMOTIONAL","COMPLIMENTARY","TRIAL","LEGACY","UNKNOWN").contains(classification))throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unsupported membership classification");
  return admin.authorized(jwt,session,request,"finance.read","Review source-backed membership provenance",false,db->{
   String where=" where grant_id>:after";var params=new HashMap<String,Object>();params.put("after",after);params.put("limit",limit+1);
   if(!classification.isEmpty()){where+=" and classification=:class";params.put("class",classification);}
   var found=rows(db.sql("select grant_id,entitlement,source_kind,classification,provenance,campaign_id,starts_at,expires_at,revoked_at,observed_at,(starts_at<=statement_timestamp() and (expires_at is null or expires_at>statement_timestamp()) and revoked_at is null) as access_current from billing_private.membership_provenance"+where+" order by grant_id limit :limit").params(params));
   boolean more=found.size()>limit;var items=new ArrayList<>(found.subList(0,Math.min(found.size(),limit)));var result=new LinkedHashMap<String,Object>();result.put("items",items);result.put("next_after",more?items.getLast().get("grant_id"):null);result.put("limit",limit);
   result.put("scope","Current grant source metadata, not unique subscriber counts or historical paid access. Access eligibility is unchanged. LEGACY records reflect explicit legacy sources; YEAR_ONE_PROMOTIONAL requires the prospective independently approved founding-year-one-v1 campaign. Other historical promotion and Google sources remain UNKNOWN without classification evidence.");
   result.put("unavailable_classifications",List.of("PAID_VERIFIED: no verified charge/settlement relationship installed","TRIAL: no explicit verified trial-phase adapter installed","COMPLIMENTARY: no authorized complimentary-grant source installed"));return result;
  });
 }
 @GetMapping("/{id}")
 public Map<String,Object> detail(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,HttpServletRequest request){
  require();return admin.authorized(jwt,session,request,"finance.read","Review minimized billing processing history",false,db->{
   var record=one(db.sql("select id,kind,state,outcome_code,attempts,revision,created_at,updated_at,lease_until,substring(provider_ref,1,12) as provider_reference from billing_private.processing where id=:id").param("id",id));
   var timeline=rows(db.sql("select id,event,code,occurred_at from billing_private.processing_events where operation_id=:id order by occurred_at desc,id desc limit 101").param("id",id));
   boolean more=timeline.size()>100;if(more)timeline=timeline.subList(0,100);
   var memberships=rows(db.sql("select m.grant_id,m.classification,m.provenance,m.campaign_id,m.starts_at,m.expires_at,m.revoked_at from billing_private.membership_provenance m join billing_private.processing p on p.provider_ref=m.provider_ref where p.id=:id order by m.grant_id limit 50").param("id",id));
   return Map.of("record",record,"timeline",timeline,"timeline_capped",more,"related_memberships",memberships,"provenance","Business outcomes are recorded atomically with source writes. A voided-purchase observation is not a verified refund amount. Uncertain and expired-lease outcomes require review; this view cannot retry a provider, change access or refund money.");
  });
 }
}
