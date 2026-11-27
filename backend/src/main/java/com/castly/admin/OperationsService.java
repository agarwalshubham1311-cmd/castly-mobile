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
  public Page directory(JdbcClient db,String kind,UUID after,int limit,String status,String category,UUID reference,LocalDate from,LocalDate until,LocalDate scheduled) {
    permission(kind);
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
    return page(rows(db.sql("select kind,id,status,category,created_at,scheduled_date,client_id,talent_id,facts::text,updated_at from admin_private.ops_records"+where+" order by id limit :limit").params(params)),limit);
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
    result.put("cases",rows(db.sql("select id,category,status,priority,assigned_to,version from admin_private.support_cases where resource_id=:id order by id limit 50").param("id",id)));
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
    result.put("unassigned",support ? rows(db.sql("select id,status,priority,created_at from admin_private.support_cases where category<>'investigation' and assigned_to is null and status not in('RESOLVED','CLOSED') order by id limit 25")) : List.of());
    result.put("scope","Bounded first 25 records per view, not total counts; upcoming means accepted and scheduled within seven UTC days including today. No SLA deadline inferred.");
    return result;
  }
  public Page cases(JdbcClient db,UUID after,int limit,String status) { return cases(db,after,limit,status,false); }
  public Page cases(JdbcClient db,UUID after,int limit,String status,boolean investigation) {
    var params=new HashMap<String,Object>();params.put("after",after);params.put("limit",limit+1);
    String where=" where category"+(investigation?"=":"<>")+"'investigation' and id>:after";
    if(!status.isBlank()){where+=" and status=:status";params.put("status",status);}
    return page(rows(db.sql("select id,category,resource_id,priority,status,assigned_to,version,created_at,updated_at,due_at from admin_private.support_cases"+where+" order by id limit :limit").params(params)),limit);
  }
  public Map<String,Object> caseDetail(JdbcClient db,UUID id) {
    return Map.of("record",one(db.sql("select * from admin_private.support_cases where id=:id").param("id",id)),
      "history",rows(db.sql("select id,actor_id,status,assigned_to,version,occurred_at from admin_private.case_events where case_id=:id order by id desc limit 100").param("id",id)),
      "notes",rows(db.sql("select id,actor_id,note,created_at from admin_private.case_notes where case_id=:id order by created_at desc,id limit 50").param("id",id)),
      "sla","UNCONFIGURED: no contractual deadline or automatic penalty");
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
    var existing=rows(db.sql("select id,case_id,note,created_at from admin_private.case_notes where actor_id=private.request_user_id() and request_key=:key").param("key",key));
    if(!existing.isEmpty()){var v=existing.getFirst();if(!v.get("case_id").toString().equals(id.toString())||!v.get("note").equals(note.trim()))throw conflict();return v;}
    return one(db.sql("insert into admin_private.case_notes(case_id,request_key,note) values(:id,:key,:note) returning id,case_id,note,created_at").param("id",id).param("key",key).param("note",note.trim()));
  }
  static ResponseStatusException conflict(){return new ResponseStatusException(HttpStatus.CONFLICT,"Case changed or request key reused; reload before retrying");}
  public record CaseInput(@jakarta.validation.constraints.NotNull UUID requestKey,@jakarta.validation.constraints.Pattern(regexp="user|talent|booking|verification|restriction|appeal|subscription|dispute|report|investigation") @jakarta.validation.constraints.NotNull String category,@jakarta.validation.constraints.NotNull UUID resourceId,@jakarta.validation.constraints.Pattern(regexp="LOW|NORMAL|HIGH|URGENT") @jakarta.validation.constraints.NotNull String priority){}
  public record CaseChange(@jakarta.validation.constraints.Min(1) long version,@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Pattern(regexp="OPEN|ASSIGNED|IN_PROGRESS|WAITING_FOR_USER|ESCALATED|RESOLVED|CLOSED") String status,UUID assignedTo,@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Pattern(regexp="LOW|NORMAL|HIGH|URGENT") String priority){}
}
