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
   var found=rows(db.sql("select id,kind,state,outcome_code,attempts,created_at,updated_at,lease_until,substring(provider_ref,1,12) as provider_reference,case when state='STARTED' and lease_until<statement_timestamp() then 'EXPIRED_LEASE_REQUIRES_REVIEW' else state end as observed_state from billing_private.processing"+where+" order by created_at desc,id desc limit :limit").params(params));
   boolean more=found.size()>limit;var items=new ArrayList<>(found.subList(0,Math.min(found.size(),limit)));var result=new LinkedHashMap<String,Object>();result.put("items",items);result.put("limit",limit);result.put("next_before_at",more?items.getLast().get("created_at"):null);result.put("next_before_id",more?items.getLast().get("id"):null);
   result.put("counters",rows(db.sql("select kind,state,sum(value) as value,max(updated_at) as updated_at from billing_private.processing_counts group by kind,state order by kind,state limit 15")));
   result.put("counter_scope","Exact recorded processing-state totals, independent of this filtered preview. Expired STARTED leases are not silently counted as successful or confirmed failed. No membership or revenue inference.");
   result.put("age_scope","Age is elapsed time from operation creation, not the latest retry. UTC timestamps; no historical records before ledger installation are inferred.");return result;
  });
 }
 @GetMapping("/{id}")
 public Map<String,Object> detail(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,HttpServletRequest request){
  require();return admin.authorized(jwt,session,request,"finance.read","Review minimized billing processing history",false,db->{
   var record=one(db.sql("select id,kind,state,outcome_code,attempts,created_at,updated_at,lease_until,substring(provider_ref,1,12) as provider_reference from billing_private.processing where id=:id").param("id",id));
   var timeline=rows(db.sql("select id,event,code,occurred_at from billing_private.processing_events where operation_id=:id order by occurred_at desc,id desc limit 101").param("id",id));
   boolean more=timeline.size()>100;if(more)timeline=timeline.subList(0,100);
   return Map.of("record",record,"timeline",timeline,"timeline_capped",more,"provenance","Business outcomes are recorded atomically with source writes. A voided-purchase observation is not a verified refund amount. Uncertain and expired-lease outcomes require review; this view cannot retry a provider, change access or refund money.");
  });
 }
}
