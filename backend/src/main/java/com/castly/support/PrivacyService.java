package com.castly.support;

import static com.castly.api.ActorDatabase.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PrivacyService {
  private static ResponseStatusException reused(){return new ResponseStatusException(HttpStatus.CONFLICT,"Privacy request key belongs to another intent");}
  public List<Map<String,Object>> requests(JdbcClient db,UUID id) {
    return rows(db.sql("select q.id,q.kind,q.created_at,d.approved,f.completed_at from support_private.privacy_requests q left join support_private.privacy_decisions d on d.request_id=q.id left join support_private.request_fulfillments f on f.request_id=q.id where q.case_id=:id order by q.created_at desc,q.id limit 50").param("id",id));
  }
  public Map<String,Object> request(JdbcClient db,UUID id,String kind,UUID key) {
    var prior=rows(db.sql("select id,case_id,kind from support_private.privacy_requests where requester_id=private.request_user_id() and request_key=:key").param("key",key));
    if(!prior.isEmpty()){var row=prior.getFirst();if(!row.get("case_id").toString().equals(id.toString())||!row.get("kind").equals(kind))throw reused();return row;}
    return one(db.sql("insert into support_private.privacy_requests(case_id,kind,request_key) values(:id,:kind,:key) returning id,kind,created_at").param("id",id).param("kind",kind).param("key",key));
  }
  public Map<String,Object> holds(JdbcClient db,UUID id) {
    one(db.sql("select case_id from support_private.case_access where case_id=:id").param("id",id));
    return Map.of("holds",rows(db.sql("select h.id,h.reason,h.actor_id,h.created_at,r.actor_id as released_by,r.created_at as released_at from support_private.legal_holds h left join support_private.hold_releases r on r.hold_id=h.id where h.case_id=:id order by h.created_at desc,h.id limit 50").param("id",id)),"requests",requests(db,id),"eligible_now",db.sql("select support_private.retention_eligible(:id)").param("id",id).query(Boolean.class).single(),"scope","Eligibility snapshot only; actual cleanup rechecks legal holds, source obligations and closure under locks. No cleanup is performed by this API.");
  }
  public Map<String,Object> hold(JdbcClient db,UUID id,String reason,UUID key) {
    one(db.sql("select case_id from support_private.case_access where case_id=:id").param("id",id));
    var prior=rows(db.sql("select id,case_id,reason from support_private.legal_holds where actor_id=private.request_user_id() and request_key=:key").param("key",key));
    if(!prior.isEmpty()){var row=prior.getFirst();if(!row.get("case_id").toString().equals(id.toString())||!row.get("reason").equals(reason.trim()))throw reused();return row;}
    return one(db.sql("insert into support_private.legal_holds(case_id,request_key,reason) values(:id,:key,:reason) returning id,case_id,created_at").param("id",id).param("key",key).param("reason",reason.trim()));
  }
  public Map<String,Object> release(JdbcClient db,UUID hold,String reason,UUID key) {
    one(db.sql("select id from support_private.legal_holds where id=:id").param("id",hold));
    var prior=rows(db.sql("select id,hold_id,reason from support_private.hold_releases where actor_id=private.request_user_id() and request_key=:key").param("key",key));
    if(!prior.isEmpty()){var row=prior.getFirst();if(!row.get("hold_id").toString().equals(hold.toString())||!row.get("reason").equals(reason.trim()))throw reused();return row;}
    return one(db.sql("insert into support_private.hold_releases(hold_id,request_key,reason) values(:id,:key,:reason) returning id,hold_id,created_at").param("id",hold).param("key",key).param("reason",reason.trim()));
  }
  public Map<String,Object> decide(JdbcClient db,UUID id,boolean approved,String code,UUID key) {
    one(db.sql("select id from support_private.privacy_requests where id=:id").param("id",id));
    var prior=rows(db.sql("select id,request_id,approved,code from support_private.privacy_decisions where actor_id=private.request_user_id() and request_key=:key").param("key",key));
    if(!prior.isEmpty()){var row=prior.getFirst();if(!row.get("request_id").toString().equals(id.toString())||!row.get("approved").equals(approved)||!row.get("code").equals(code))throw reused();return row;}
    return one(db.sql("insert into support_private.privacy_decisions(request_id,request_key,approved,code) values(:id,:key,:approved,:code) returning id,request_id,approved,code,created_at").param("id",id).param("key",key).param("approved",approved).param("code",code));
  }
  public List<Map<String,Object>> runs(JdbcClient db) {
    return rows(db.sql("select id,policy_version,dry_run,created_at,completed_at,status,checked_cases,candidate_messages,candidate_notes,redacted_messages,redacted_notes,projection_warnings from support_private.retention_runs order by created_at desc,id limit 50"));
  }
  public List<Map<String,Object>> dryRun(JdbcClient db,UUID after,int limit) {
    return rows(db.sql("select c.case_id,c.closed_at,s.messages,s.notes,support_private.retention_eligible(c.case_id) as eligible from support_private.case_clock c join support_private.content_state s using(case_id) where c.case_id>:after and c.closed_at is not null and s.messages+s.notes>0 order by c.case_id limit :limit").param("after",after).param("limit",limit));
  }
}
