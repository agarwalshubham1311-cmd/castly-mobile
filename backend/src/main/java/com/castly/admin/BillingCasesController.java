package com.castly.admin;
import static com.castly.api.ActorDatabase.*;
import com.castly.support.SupportService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController @Validated @RequestMapping("/api/v1/admin/operations/billing")
public class BillingCasesController {
 @org.springframework.beans.factory.annotation.Autowired private com.fasterxml.jackson.databind.ObjectMapper json;
 private final AdminService admin;private final OperationsService cases;private final SupportService clocks;private final OperationsSettings operations;private final boolean enabled,support;
 public BillingCasesController(AdminService admin,OperationsService cases,SupportService clocks,OperationsSettings operations,@Value("${castly.billing.operations-enabled:false}") boolean enabled,@Value("${castly.support.enabled:false}") boolean support){this.admin=admin;this.cases=cases;this.clocks=clocks;this.operations=operations;this.enabled=enabled;this.support=support;}
 private void require(){operations.require(operations.operations()&&enabled&&support);}
 public record Create(@NotNull UUID requestKey,@NotBlank @Pattern(regexp="LOW|NORMAL|HIGH|URGENT") String priority,@NotBlank @Size(min=12,max=4000) String note){}
 public record Change(@Min(1) long version,@Min(1) long sourceRevision,@NotBlank @Pattern(regexp="OPEN|ASSIGNED|IN_PROGRESS|ESCALATED|RESOLVED|CLOSED") String status,UUID assignedTo,@NotBlank @Pattern(regexp="LOW|NORMAL|HIGH|URGENT") String priority,@NotNull UUID requestKey,@NotBlank @Size(min=12,max=4000) String note){}
 @GetMapping("/{operation}/cases")
 public Map<String,Object> list(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID operation,HttpServletRequest request){
  require();return admin.authorized(jwt,session,request,"finance.read","Review finance-scoped reconciliation cases",false,db->{
   one(db.sql("select id from billing_private.processing where id=:id").param("id",operation));
   return Map.of("items",rows(db.sql("select id,status,priority,assigned_to,version,created_at,updated_at from admin_private.support_cases where category='billing' and resource_id=:id order by (status not in('RESOLVED','CLOSED')) desc,created_at desc,id desc limit 25").param("id",operation)),"scope","At most 25 current/prior operational review cases. Resolution records an administrative finding, not a changed subscription, verified provider success or refund.");
  });
 }
 @PostMapping("/{operation}/cases")
 public Map<String,Object> create(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID operation,@Valid @RequestBody Create input,HttpServletRequest request){
  require();return admin.authorized(jwt,session,request,"billing.manage","Open finance-scoped reconciliation case",true,db->{
   one(db.sql("select id from billing_private.processing where id=:id").param("id",operation));
   db.sql("select pg_advisory_xact_lock(hashtextextended(:id,7203))").param("id",operation.toString()).query().singleRow();
   var prior=rows(db.sql("select id,category,resource_id,request_priority from admin_private.support_cases where created_by=private.request_user_id() and request_key=:key").param("key",input.requestKey()));
   UUID id;
   if(!prior.isEmpty()){
    var row=prior.getFirst();if(!"billing".equals(row.get("category"))||!operation.toString().equals(row.get("resource_id").toString())||!input.priority().equals(row.get("request_priority")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Case request key belongs to another intent");
    id=UUID.fromString(row.get("id").toString());
   }else{
    if(db.sql("select exists(select 1 from admin_private.support_cases where category='billing' and resource_id=:id and status not in('RESOLVED','CLOSED'))").param("id",operation).query(Boolean.class).single())throw new ResponseStatusException(HttpStatus.CONFLICT,"An active reconciliation case already exists; reload its history");
    id=UUID.fromString(one(db.sql("insert into admin_private.support_cases(request_key,category,resource_id,priority) values(:key,'billing',:operation,:priority) returning id").param("key",input.requestKey()).param("operation",operation).param("priority",input.priority())).get("id").toString());
   }
   cases.appendNote(db,id,input.requestKey(),input.note());return view(db,id);
  });
 }
 @GetMapping("/cases/{id}")
 public Map<String,Object> detail(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,HttpServletRequest request){
  require();return admin.authorized(jwt,session,request,"finance.read","Review confidential billing case history",true,db->view(db,id));
 }
 @PatchMapping("/cases/{id}")
 public Map<String,Object> change(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@Valid @RequestBody Change input,HttpServletRequest request){
  require();return admin.authorized(jwt,session,request,"billing.manage","Update finance-scoped reconciliation coordination",true,db->{
   var reference=one(db.sql("select resource_id from admin_private.support_cases where id=:id and category='billing'").param("id",id));
   UUID operationId=UUID.fromString(reference.get("resource_id").toString());
   db.sql("select pg_advisory_xact_lock(hashtextextended(:id,7205))").param("id",operationId.toString()).query().singleRow();
   long revision=db.sql("select revision from billing_private.processing where id=:operation").param("operation",operationId).query(Long.class).single();
   if(revision!=input.sourceRevision())throw new ResponseStatusException(HttpStatus.CONFLICT,"Billing source changed; reload before reviewing");
   db.sql("select set_config('castly.billing.review_revision',:revision,true)").param("revision",Long.toString(revision)).query().singleRow();
   var current=one(db.sql("select id,status,version from admin_private.support_cases where id=:id and category='billing' for update").param("id",id));
   if(((Number)current.get("version")).longValue()!=input.version())throw new ResponseStatusException(HttpStatus.CONFLICT,"Case changed; reload before retrying");
   var change=new OperationsService.CaseChange(input.version(),input.status(),input.assignedTo(),input.priority());
   boolean reopening=Set.of("CLOSED","RESOLVED").contains(current.get("status"))&&"IN_PROGRESS".equals(input.status());
   if(reopening){cases.changeCase(db,id,change);cases.appendNote(db,id,input.requestKey(),input.note());}
   else {cases.appendNote(db,id,input.requestKey(),input.note());cases.changeCase(db,id,change);}
   return view(db,id);
  });
 }
 private Map<String,Object> notes(org.springframework.jdbc.core.simple.JdbcClient db,UUID id,java.time.Instant before,UUID beforeId,int limit){
  one(db.sql("select id from admin_private.support_cases where id=:id and category='billing'").param("id",id));
  var found=rows(db.sql("select n.id,n.actor_id,coalesce(b.body,'[Content redacted under retention policy]') as note,n.created_at from admin_private.case_notes n join support_private.note_content b on b.note_id=n.id where n.case_id=:id and (n.created_at,n.id)<(:before,:before_id) order by n.created_at desc,n.id desc limit :limit").param("id",id).param("before",before.atOffset(java.time.ZoneOffset.UTC)).param("before_id",beforeId).param("limit",limit+1));
  var items=new ArrayList<Map<String,Object>>();int bytes=0;
  for(var row:found){int size;try{size=json.writeValueAsBytes(row).length;}catch(com.fasterxml.jackson.core.JsonProcessingException error){throw new IllegalStateException("Note serialization unavailable");}if(items.size()==limit||bytes+size>120000)break;items.add(row);bytes+=size;}
  boolean more=found.size()>items.size();var result=new LinkedHashMap<String,Object>();result.put("items",items);result.put("has_more",more);result.put("next_before_at",more?items.getLast().get("created_at"):null);result.put("next_before_id",more?items.getLast().get("id"):null);return result;
 }
 private Map<String,Object> view(org.springframework.jdbc.core.simple.JdbcClient db,UUID id){
  var result=new LinkedHashMap<String,Object>();result.put("record",one(db.sql("select id,category,resource_id,priority,status,assigned_to,version,created_at,updated_at from admin_private.support_cases where id=:id and category='billing'").param("id",id)));
  result.put("history",rows(db.sql("select id,status,assigned_to,version,occurred_at from admin_private.case_events where case_id=:id order by id desc limit 100").param("id",id)));
  var page=notes(db,id,java.time.Instant.parse("9999-12-31T23:59:59Z"),UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff"),25);result.put("notes",page.get("items"));result.put("note_page",page);result.put("clock",clocks.sla(db,id));
  var source=one(db.sql("select p.revision,p.state from billing_private.processing p join admin_private.support_cases c on c.resource_id=p.id where c.id=:id and c.category='billing'").param("id",id));result.put("source_revision",source.get("revision"));result.put("source_state",source.get("state"));return result;
 }
 @GetMapping("/cases/{id}/notes")
 public Map<String,Object> notePage(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@PathVariable UUID id,@RequestParam(name="before_at",defaultValue="9999-12-31T23:59:59Z") java.time.Instant before,@RequestParam(name="before_id",defaultValue="ffffffff-ffff-ffff-ffff-ffffffffffff") UUID beforeId,@RequestParam(defaultValue="25") @Min(1) @Max(25) int limit,HttpServletRequest request){
  require();return admin.authorized(jwt,session,request,"finance.read","Read bounded confidential billing findings",true,db->notes(db,id,before,beforeId,limit));
 }
 @GetMapping("/eligible-staff")
 public List<Map<String,Object>> staff(@AuthenticationPrincipal Jwt jwt,@RequestHeader("X-Castly-Admin-Session") UUID session,@RequestParam(defaultValue="00000000-0000-0000-0000-000000000000") UUID after,HttpServletRequest request){
  require();return admin.authorized(jwt,session,request,"finance.read","Review minimal eligible finance assignment identifiers",false,db->rows(db.sql("select user_id from billing_private.case_staff_directory where user_id>:after order by user_id limit 50").param("after",after)));
 }
}
