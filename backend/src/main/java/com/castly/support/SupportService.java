package com.castly.support;

import static com.castly.api.ActorDatabase.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Dedicated support contract. Booking conversations and confidential notes are never reused. */
@Service
public class SupportService {
  public static final UUID ZERO = new UUID(0, 0);
  public static final UUID LAST = UUID.fromString("ffffffff-ffff-ffff-ffff-ffffffffffff");
  public static final Instant END = Instant.parse("9999-12-31T23:59:59Z");
  private void lock(JdbcClient db, UUID id) {
    db.sql("select support_private.lock_case(:id)").param("id", id).query().singleRow();
  }
  private void participant(JdbcClient db, UUID id) {
    if (!db.sql("select support_private.participant(:id)").param("id", id).query(Boolean.class).single())
      throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Case participant access is required");
  }
  public Map<String,Object> ownerCase(JdbcClient db, UUID id) {
    return one(db.sql("select a.case_id as id,c.status,c.started_at as created_at,c.updated_at from support_private.case_access a join support_private.case_clock c using(case_id) where a.case_id=:id and not a.confidential and a.owner_id=private.request_user_id()").param("id", id));
  }
  public Map<String,Object> ownerCases(JdbcClient db, UUID after, int limit) {
    var found=rows(db.sql("select a.case_id as id,c.status,c.started_at as created_at,c.updated_at,exists(select 1 from support_private.messages m where m.case_id=a.case_id and m.sender_id<>private.request_user_id() and m.created_at>coalesce((select read_at from support_private.reads r where r.case_id=a.case_id and r.user_id=private.request_user_id()),'epoch'::timestamptz)) as unread from support_private.case_access a join support_private.case_clock c using(case_id) where a.owner_id=private.request_user_id() and not a.confidential and a.case_id>:after order by a.case_id limit :limit").param("after", after).param("limit",limit+1));
    var result=new LinkedHashMap<String,Object>();boolean more=found.size()>limit;
    var items=found.subList(0,Math.min(limit,found.size()));result.put("items",items);result.put("next_after",more?items.getLast().get("id"):null);return result;
  }
  public Map<String,Object> messages(JdbcClient db, UUID id, Instant before, UUID beforeId, int limit) {
    participant(db,id);
    if (before.isBefore(Instant.EPOCH)||before.isAfter(END)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid history cursor");
    var found=rows(db.sql("select m.id,m.case_id,case when m.sender_id=private.request_user_id() then 'you' when m.from_staff then 'support' else 'owner' end as author,m.from_staff,m.information_request,m.created_at,coalesce(b.body,'[Content redacted under retention policy]') as body,b.redacted_at is not null as redacted from support_private.messages m join support_private.message_content b on b.message_id=m.id where m.case_id=:id and (m.created_at,m.id)<(:before,:before_id) order by m.created_at desc,m.id desc limit :limit").param("id",id).param("before",before.atOffset(ZoneOffset.UTC)).param("before_id",beforeId).param("limit",limit+1));
    boolean more=found.size()>limit;var items=found.subList(0,Math.min(limit,found.size()));
    var result=new LinkedHashMap<String,Object>();result.put("items",items);result.put("has_more",more);
    result.put("next_before_at",more?items.getLast().get("created_at"):null);result.put("next_before_id",more?items.getLast().get("id"):null);return result;
  }
  public Map<String,Object> reply(JdbcClient db, UUID id, UUID key, String text, boolean requestInformation) {
    lock(db,id);participant(db,id);String body=text.trim();
    var prior=rows(db.sql("select id,body_digest=sha256(convert_to(:body,'UTF8')) and information_request=:information as same_intent from support_private.messages where case_id=:id and sender_id=private.request_user_id() and request_key=:key").param("body",body).param("information",requestInformation).param("id",id).param("key",key));
    if (!prior.isEmpty()) {
      if (!Boolean.TRUE.equals(prior.getFirst().get("same_intent"))) throw new ResponseStatusException(HttpStatus.CONFLICT,"Request key belongs to a different reply");
      return Map.of("id",prior.getFirst().get("id"),"replayed",true);
    }
    if (db.sql("select status in('RESOLVED','CLOSED') from support_private.case_clock where case_id=:id").param("id",id).query(Boolean.class).single())
      throw new ResponseStatusException(HttpStatus.CONFLICT,"Case must be reopened before replying");
    db.sql("select set_config('request.support.body',:body,true)").param("body",body).query().singleRow();
    return one(db.sql("insert into support_private.messages(case_id,request_key,information_request) values(:id,:key,:information) returning id,created_at").param("id",id).param("key",key).param("information",requestInformation));
  }
  public void read(JdbcClient db, UUID id) {
    lock(db,id);participant(db,id);
    db.sql("insert into support_private.reads(case_id) values(:id) on conflict(case_id,user_id) do update set read_at=clock_timestamp()").param("id",id).update();
    db.sql("update support_private.alerts set read_at=clock_timestamp() where case_id=:id and recipient_id=private.request_user_id() and read_at is null").param("id",id).update();
  }
  public Map<String,Object> sla(JdbcClient db,UUID id) {
    var result=one(db.sql("select c.*,greatest(0,extract(epoch from(coalesce(first_response_at,resolved_at,clock_timestamp())-started_at))) as first_response_seconds,greatest(0,extract(epoch from(coalesce(resolved_at,clock_timestamp())-started_at))-paused_seconds-case when paused_at is not null then extract(epoch from(clock_timestamp()-paused_at)) else 0 end) as resolution_seconds,first_breach or (first_response_at is null and coalesce(resolved_at,clock_timestamp())>first_due_at) as first_overdue,resolution_breach or (resolved_at is null and paused_at is null and clock_timestamp()>resolution_due_at) as resolution_overdue,priority='P0' and status not in('RESOLVED','CLOSED') as critical_monitoring from support_private.case_clock c where case_id=:id").param("id",id));
    boolean confidential=Boolean.TRUE.equals(one(db.sql("select confidential from support_private.case_access where case_id=:id").param("id",id)).get("confidential"));
    result.put("first_response_applicable",!confidential);
    if(!Boolean.TRUE.equals(result.get("history_complete"))) {
      for(String field:List.of("first_response_seconds","resolution_seconds","first_overdue","resolution_overdue"))result.put(field,null);
      result.put("history_availability","UNAVAILABLE: legacy first-response and pause history was not recorded; deadlines are current-policy references, not reconstructed historical SLA performance.");
    }else result.put("history_availability","Recorded from case creation under versioned internal targets");
    if(confidential){result.put("first_response_seconds",null);result.put("first_overdue",false);}
    result.put("can_reply",db.sql("select support_private.participant(:id)").param("id",id).query(Boolean.class).single());
    result.put("presentation_timezone","Asia/Kolkata");result.put("contract","Internal targets, not contractual guarantees. Elapsed calendar time; reopening never resets original start or recorded breaches.");
    result.put("history",rows(db.sql("select id,event,priority,status,paused_seconds,first_breach,resolution_breach,occurred_at from support_private.clock_events where case_id=:id order by id desc limit 100").param("id",id)));
    result.put("access",one(db.sql("select owner_id,assigned_to,confidential from support_private.case_access where case_id=:id").param("id",id)));
    return result;
  }
  public Map<String,Object> designate(JdbcClient db,UUID id,UUID owner,UUID key) {
    lock(db,id);
    var prior=rows(db.sql("select id,case_id,owner_id from support_private.owner_designations where actor_id=private.request_user_id() and request_key=:key").param("key",key));
    if (!prior.isEmpty()) {
      var row=prior.getFirst();if(!row.get("case_id").toString().equals(id.toString())||!row.get("owner_id").toString().equals(owner.toString())) throw new ResponseStatusException(HttpStatus.CONFLICT,"Owner designation key reused");return row;
    }
    return one(db.sql("insert into support_private.owner_designations(case_id,owner_id,request_key) values(:id,:owner,:key) returning id,case_id,owner_id").param("id",id).param("owner",owner).param("key",key));
  }
  public Map<String,Object> staff(JdbcClient db,UUID id,UUID staff,boolean revoke,UUID key) {
    lock(db,id);
    one(db.sql("select id from admin_private.support_cases where id=:id and category<>'investigation'").param("id",id));
    var prior=rows(db.sql("select id,case_id,staff_id,revoke from support_private.staff_commands where actor_id=private.request_user_id() and request_key=:key").param("key",key));
    if(!prior.isEmpty()) {var row=prior.getFirst();if(!row.get("case_id").toString().equals(id.toString())||!row.get("staff_id").toString().equals(staff.toString())||!row.get("revoke").equals(revoke)) throw new ResponseStatusException(HttpStatus.CONFLICT,"Staff command key reused");return row;}
    return one(db.sql("insert into support_private.staff_commands(case_id,staff_id,revoke,request_key) values(:id,:staff,:revoke,:key) returning id,case_id,staff_id,revoke").param("id",id).param("staff",staff).param("revoke",revoke).param("key",key));
  }
}
