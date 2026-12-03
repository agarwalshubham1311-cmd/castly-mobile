package com.castly.admin;

import static com.castly.api.ActorDatabase.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class OperationsService {
  @org.springframework.beans.factory.annotation.Value("${castly.admin.enforcement-enabled:false}") private boolean enforcementEnabled;
  static final UUID ZERO = new UUID(0,0);
  public static String permission(String kind) {
    return switch(kind) {
      case "booking" -> "bookings.read";
      case "dispute" -> "bookings.manage";
      case "report" -> "reports.review";
      case "subscription", "grant" -> "subscriptions.read";
      default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unsupported directory");
    };
  }
  public record Page(List<Map<String,Object>> items, UUID nextAfter, int limit) {}
  public Page directory(JdbcClient db,String kind,UUID after,int limit,String status,String category,UUID reference,LocalDate from,LocalDate until,LocalDate scheduled,String cancellationCode) {
    permission(kind);
    if(!cancellationCode.isBlank()&&(!kind.equals("booking")||!Set.of("SCHEDULE_CONFLICT","CLIENT_REQUEST","TALENT_UNAVAILABLE","REQUIREMENTS_CHANGED","MUTUAL_AGREEMENT","PERSONAL_EMERGENCY","COMMUNICATION_ISSUE","SAFETY_CONCERN","OTHER","NOT_SPECIFIED").contains(cancellationCode)))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose an existing booking cancellation code");
    if(from!=null && until!=null && (from.isAfter(until)||from.plusDays(366).isBefore(until)))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Date range must be ordered and at most 366 days");
    var params=new HashMap<String,Object>();
    params.put("kind",kind);params.put("after",after);params.put("limit",limit+1);
    String where=" where kind=:kind and id>:after";
    if(!status.isBlank()){where+=" and status=:status";params.put("status",status);}
    if(!category.isBlank()){where+=" and category=:category";params.put("category",category);}
    if(reference!=null){where+=" and (id=:ref or client_id=:ref or talent_id=:ref)";params.put("ref",reference);}
    if(from!=null){where+=" and created_at>=:from";params.put("from",from.atStartOfDay().atOffset(ZoneOffset.UTC));}
    if(until!=null){where+=" and created_at<:until";params.put("until",until.plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC));}
    if(scheduled!=null){where+=" and scheduled_date=:scheduled";params.put("scheduled",scheduled);}
    if(!cancellationCode.isBlank()){where+=" and exists(select 1 from marketplace_private.cancellation_reasons r where r.booking_id=admin_private.ops_records.id and r.code=:cancel)";params.put("cancel",cancellationCode);}
    String cancellation=kind.equals("booking")?",(select code from marketplace_private.cancellation_reasons r where r.booking_id=admin_private.ops_records.id) as cancellation_code":"";
    return page(rows(db.sql("select kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts::text,updated_at"+cancellation+" from admin_private.ops_records"+where+" order by id limit :limit").params(params)),limit);
  }
  static Page page(List<Map<String,Object>> found,int limit) {
    boolean more=found.size()>limit;
    var items=new ArrayList<>(found.subList(0,Math.min(limit,found.size())));
    return new Page(items,more?UUID.fromString(items.getLast().get("id").toString()):null,limit);
  }
  public Map<String,Object> detail(JdbcClient db,String kind,UUID id) {
    permission(kind);
    var result=new LinkedHashMap<String,Object>();
    result.put("record",one(db.sql("select kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts::text,updated_at from admin_private.ops_records where kind=:kind and id=:id").param("kind",kind).param("id",id)));
    result.put("timeline",rows(db.sql("select id,status,occurred_at from admin_private.ops_history where kind=:kind and resource_id=:id order by id desc limit 100").param("kind",kind).param("id",id)));
    var linked=rows(db.sql("select id,category,status,priority,assigned_to,version from admin_private.support_cases where category=:kind and resource_id=:id order by id limit 51").param("kind",kind.equals("grant")?"subscription":kind).param("id",id));
    result.put("cases",linked.subList(0,Math.min(50,linked.size())));
    result.put("cases_have_more",linked.size()>50);
    result.put("case_scope","At most 50 visible same-domain cases, not a total. ESCALATED is a recorded support state, never a misconduct finding. Confidential finance and investigation cases are reviewed only in their dedicated workspaces.");
    if(kind.equals("booking")) {
      result.put("cancellation",rows(db.sql("select code,created_at from marketplace_private.cancellation_reasons where booking_id=:id").param("id",id)));
      boolean permitted=enforcementEnabled&&db.sql("select private.admin_permission('accounts.read')").query(Boolean.class).single();
      result.put("participant_restrictions_available",permitted);
      if(permitted){
        @SuppressWarnings("unchecked") var record=(Map<String,Object>)result.get("record");
        result.put("participant_restrictions",rows(db.sql("select p.participant,coalesce(case when e.until_at<=statement_timestamp() then 'ACTIVE' else e.state end,'ACTIVE') as state,e.until_at from (values('CLIENT',cast(:client as uuid)),('TALENT',cast(:talent as uuid))) p(participant,user_id) left join enforcement_private.accounts e using(user_id) order by p.participant").param("client",record.get("client_id")).param("talent",record.get("talent_id"))));
      }else result.put("participant_restrictions",List.of());
      result.put("restriction_scope","Current observation only under accounts.read and the enforcement module; historical booking status, decisions and counterparty obligations are unchanged. Follow the original account-review workflow for any action.");
    }
    result.put("timeline_note","Only transitions recorded after operations migration installation; no prior events inferred.");
    result.put("evidence","UNAVAILABLE here: use the existing roster, consent and recent-MFA evidence workflow.");
    // The projection's existing RLS retains the separate dispute-review permission.
    result.put("related_disputes",kind.equals("booking") ? rows(db.sql("select id,status,created_at from admin_private.ops_records where kind='dispute' and facts->>'booking_id'=:booking order by id limit 50").param("booking",id.toString())) : List.of());
    return result;
  }
  public Map<String,Object> workload(JdbcClient db) {
    LocalDate today=LocalDate.now(ZoneOffset.UTC);
    boolean bookings=db.sql("select private.admin_permission('bookings.read')").query(Boolean.class).single();
    boolean support=db.sql("select private.admin_permission('support.read')").query(Boolean.class).single();
    var result=new LinkedHashMap<String,Object>();
    result.put("from",today);result.put("until",today.plusDays(6));result.put("timezone","UTC");
    result.put("bookings_authorized",bookings);result.put("support_authorized",support);
    result.put("upcoming",bookings ? rows(db.sql("select id,status,scheduled_date from admin_private.ops_records where kind='booking' and status='accepted' and scheduled_date between :from and :until order by scheduled_date,id limit 25").param("from",today).param("until",today.plusDays(6))) : List.of());
    result.put("unassigned",support ? rows(db.sql("select id,status,priority,created_at from admin_private.support_cases where category not in('investigation','billing') and assigned_to is null and status not in('RESOLVED','CLOSED') order by id limit 25")) : List.of());
    var numeric=new LinkedHashMap<String,Object>();
    numeric.put("upcoming_accepted",bookings?db.sql("select coalesce(sum(value),0) from operations_private.booking_days where day between :from and :until").param("from",today).param("until",today.plusDays(6)).query(Long.class).single():null);
    for(String counter:List.of("overdue","unassigned","critical","unknown_history"))numeric.put(counter+"_cases",support?db.sql("select operations_private.prefix_count(:scope,statement_timestamp())").param("scope","case."+counter).query(Long.class).single():null);
    boolean investigations=db.sql("select private.admin_permission('trust.investigate')").query(Boolean.class).single();
    for(String counter:List.of("overdue","unassigned","critical","unknown_history"))numeric.put(counter+"_investigations",investigations?db.sql("select operations_private.prefix_count(:scope,statement_timestamp())").param("scope","investigation."+counter).query(Long.class).single():null);
    for(String metric:List.of("active_restrictions","temporary_suspensions","permanent_suspensions","pending_appeals","overdue_appeals","pending_permanent_approvals"))numeric.put(metric,null);
    if(enforcementEnabled)for(var count:rows(db.sql("select metric,case when private.admin_permission(operations_private.enforcement_metric_permission(metric)) then operations_private.enforcement_count(metric,statement_timestamp()) end as value from unnest(array['active_restrictions','temporary_suspensions','permanent_suspensions','pending_appeals','overdue_appeals','pending_permanent_approvals']) as m(metric)")))numeric.put(count.get("metric").toString(),count.get("value"));
    result.put("enforcement_inventory_scope","Current effective restriction inventory, not historical decisions; enforcement metrics share one SQL observation snapshot. Temporary expiry and overdue-appeal counters use UTC-second time-prefix cells (less than one-second observation lag). Pending appeals include significant-evidence reopen requests; overdue excludes closed/reopen-only requests. Permanent approvals include only PENDING PERMANENT proposals matching the current account version and any required UNDER_REVIEW appeal. Original authority/independence checks still apply at approval. These counts are not automated enforcement.");
    result.put("numeric",numeric);result.put("counter_precision","UTC-second time-prefix counts; deadline rounding delays a newly overdue count by less than one second. Current active states only; recorded breaches persist until resolution. Legacy cases with unrecorded response/pause history are excluded from SLA-overdue counts and shown in unknown-history counts. P0 critical counts include paused cases. No source-table COUNT scans.");
    result.put("counter_observed_at",Instant.now());
    result.put("overdue",support?rows(db.sql("with candidates as ((select c.case_id from support_private.case_clock c join support_private.case_access a using(case_id) where not a.confidential and c.history_complete and c.first_response_at is null and c.status not in('RESOLVED','CLOSED') and c.first_due_at<clock_timestamp() order by c.first_due_at,c.case_id limit 25) union (select c.case_id from support_private.case_clock c join support_private.case_access a using(case_id) where not a.confidential and c.history_complete and c.status not in('RESOLVED','CLOSED') and c.resolved_at is null and c.paused_at is null and c.resolution_due_at<clock_timestamp() order by c.resolution_due_at,c.case_id limit 25) union (select c.case_id from support_private.case_clock c join support_private.case_access a using(case_id) where not a.confidential and c.history_complete and (c.first_breach or c.resolution_breach) and c.status not in('RESOLVED','CLOSED') order by c.case_id limit 25)) select c.case_id as id,c.status,c.priority,c.started_at from candidates x join support_private.case_clock c using(case_id) order by c.started_at,c.case_id limit 25")):List.of());
    result.put("scope","Bounded first 25 records per view, not total counts; upcoming means accepted and scheduled within seven UTC days including today. No SLA deadline inferred.");
    return result;
  }
  public Page cases(JdbcClient db,UUID after,int limit,String status) { return cases(db,after,limit,status,false); }
  public Page cases(JdbcClient db,UUID after,int limit,String status,boolean investigation) {
    var params=new HashMap<String,Object>();params.put("after",after);params.put("limit",limit+1);
    String where=" where "+(investigation?"category='investigation'":"category not in('investigation','billing')")+" and id>:after";
    if(!status.isBlank()){where+=" and status=:status";params.put("status",status);}
    return page(rows(db.sql("select id,category,resource_id,priority,status,assigned_to,version,created_at,updated_at,due_at from admin_private.support_cases"+where+" order by id limit :limit").params(params)),limit);
  }
  public Map<String,Object> caseDetail(JdbcClient db,UUID id) {
    return Map.of("record",one(db.sql("select * from admin_private.support_cases where id=:id").param("id",id)),
      "history",rows(db.sql("select id,actor_id,status,assigned_to,version,occurred_at from admin_private.case_events where case_id=:id order by id desc limit 100").param("id",id)),
      "notes",rows(db.sql("select n.id,n.actor_id,coalesce(b.body,'[Content redacted]') as note,n.created_at from admin_private.case_notes n join support_private.note_content b on b.note_id=n.id where n.case_id=:id order by n.created_at desc,n.id limit 50").param("id",id)),
      "sla","Versioned internal support targets are available through the authorized SLA endpoint; no contractual guarantee or automatic penalty");
  }
  public Map<String,Object> createCase(JdbcClient db,CaseInput input) {
    var existing=rows(db.sql("select * from admin_private.support_cases where created_by=private.request_user_id() and request_key=:key").param("key",input.requestKey()));
    if(!existing.isEmpty()) {
      var v=existing.getFirst();
      if(!v.get("category").equals(input.category())||!v.get("resource_id").toString().equals(input.resourceId().toString())||!v.get("request_priority").equals(input.priority())) throw conflict();
      return v;
    }
    // Require the same underlying resource permission; unknown or hidden references fail closed.
    String kind=switch(input.category()){case "booking","dispute","report","subscription" -> input.category();default -> null;};
    if(kind!=null) one(db.sql("select id from admin_private.ops_records where kind=:kind and id=:id").param("kind",kind).param("id",input.resourceId()));
    else if(List.of("user","talent").contains(input.category())) one(db.sql("select user_id from admin_private.user_directory where user_id=:id").param("id",input.resourceId()));
    else if(input.category().equals("verification")) one(db.sql("select request_id from admin_private.verification_summaries where request_id=:id").param("id",input.resourceId()));
    else if(input.category().equals("restriction")) one(db.sql("select id from enforcement_private.decisions where id=:id").param("id",input.resourceId()));
    else if(input.category().equals("appeal")) one(db.sql("select id from enforcement_private.appeals where id=:id").param("id",input.resourceId()));
    else if(input.category().equals("investigation")) one(db.sql("select id from admin_private.ops_records where kind='report' and id=:id").param("id",input.resourceId()));
    else throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unsupported case reference");
    return one(db.sql("insert into admin_private.support_cases(request_key,category,resource_id,priority) values(:key,:category,:resource,:priority) returning *").param("key",input.requestKey()).param("category",input.category()).param("resource",input.resourceId()).param("priority",input.priority()));
  }
  public Map<String,Object> changeCase(JdbcClient db,UUID id,CaseChange input) {
    var updated=rows(db.sql("update admin_private.support_cases set status=:status,assigned_to=:assigned,priority=:priority,version=version+1 where id=:id and version=:version returning *").param("status",input.status()).param("assigned",input.assignedTo()).param("priority",input.priority()).param("id",id).param("version",input.version()));
    if(updated.isEmpty()) throw conflict();
    return updated.getFirst();
  }
  public Map<String,Object> appendNote(JdbcClient db,UUID id,UUID key,String note) {
    one(db.sql("select id from admin_private.support_cases where id=:id").param("id",id));
    var existing=rows(db.sql("select n.id,n.case_id,b.body as note,n.created_at from admin_private.case_notes n join support_private.note_content b on b.note_id=n.id where n.actor_id=private.request_user_id() and n.request_key=:key").param("key",key));
    if(!existing.isEmpty()){var v=existing.getFirst();if(!v.get("case_id").toString().equals(id.toString())||!java.util.Objects.equals(v.get("note"),note.trim()))throw conflict();return v;}
    var created=one(db.sql("insert into admin_private.case_notes(case_id,request_key,note) values(:id,:key,:note) returning id,case_id,created_at").param("id",id).param("key",key).param("note",note.trim()));created.put("note",note.trim());return created;
  }
  static ResponseStatusException conflict(){return new ResponseStatusException(HttpStatus.CONFLICT,"Case changed or request key reused; reload before retrying");}
  public record CaseInput(@jakarta.validation.constraints.NotNull UUID requestKey,@jakarta.validation.constraints.Pattern(regexp="user|talent|booking|verification|restriction|appeal|subscription|dispute|report|investigation") @jakarta.validation.constraints.NotNull String category,@jakarta.validation.constraints.NotNull UUID resourceId,@jakarta.validation.constraints.Pattern(regexp="LOW|NORMAL|HIGH|URGENT") @jakarta.validation.constraints.NotNull String priority){}
  public record CaseChange(@jakarta.validation.constraints.Min(1) long version,@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Pattern(regexp="OPEN|ASSIGNED|IN_PROGRESS|WAITING_FOR_USER|ESCALATED|RESOLVED|CLOSED") String status,UUID assignedTo,@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Pattern(regexp="LOW|NORMAL|HIGH|URGENT") String priority){}
}
