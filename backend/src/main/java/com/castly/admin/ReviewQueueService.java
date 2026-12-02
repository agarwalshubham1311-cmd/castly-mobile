package com.castly.admin;

import static com.castly.api.ActorDatabase.*;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReviewQueueService {
  public static String permission(String kind){return switch(kind){case "report"->"reports.review";case "dispute"->"bookings.manage";default->throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unsupported review queue");};}
  public static String scope(String kind){permission(kind);return kind.equals("report")?"moderation":"disputes";}
  public Map<String,Object> list(JdbcClient db,String kind,int severityRank,int priorityRank,Instant created,UUID id,int limit,String severity,String status,boolean unassigned){
    permission(kind);
    var rows=rows(db.sql("select kind,resource_id,source_status,source_created_at,assigned_to,priority,severity,severity_rank,priority_rank,version,reason_case_id,updated_at from review_private.tasks where kind=:kind and (severity_rank,priority_rank,source_created_at,resource_id)>(:severity_rank,:priority_rank,:created,:id) and (:severity='' or severity=:severity) and (:status='' or source_status=:status) and (not :unassigned or assigned_to is null) order by severity_rank,priority_rank,source_created_at,resource_id limit :limit")
      .param("kind",kind).param("severity_rank",severityRank).param("priority_rank",priorityRank).param("created",created.atOffset(ZoneOffset.UTC)).param("id",id).param("severity",severity).param("status",status).param("unassigned",unassigned).param("limit",limit+1));
    boolean more=rows.size()>limit;var items=rows.subList(0,Math.min(limit,rows.size()));var result=new LinkedHashMap<String,Object>();result.put("items",items);result.put("next",more?items.getLast():null);
    result.put("classification",kind.equals("report")?"Reported allegations, not findings":"Participant-filed disputes, not findings");
    result.put("scope","Original reviewer roster and source permissions required. Null severity means unassessed. Severity, priority and assignment do not change source decisions, bookings, payments or accounts. Pagination is a live keyset; refresh after queue changes.");return result;
  }
  public Map<String,Object> detail(JdbcClient db,String kind,UUID id){permission(kind);return Map.of("record",one(db.sql("select * from review_private.tasks where kind=:kind and resource_id=:id").param("kind",kind).param("id",id)),"history",rows(db.sql("select id,actor_id,assigned_to,priority,severity,source_status,version,reason_case_id,occurred_at from review_private.history where kind=:kind and resource_id=:id order by id desc limit 100").param("kind",kind).param("id",id)),"evidence_contract","Use the existing source review endpoint: original roster, consent, recent MFA and source Storage authorization remain authoritative.");}
  public Map<String,Object> change(JdbcClient db,String kind,UUID id,long version,UUID assigned,String priority,String severity,UUID caseId,UUID key,String reason,OperationsService operations){
    permission(kind);
    var current=one(db.sql("select * from review_private.tasks where kind=:kind and resource_id=:id for update").param("kind",kind).param("id",id));
    if(((Number)current.get("version")).longValue()!=version)throw new ResponseStatusException(HttpStatus.CONFLICT,"Review queue changed; reload before retrying");
    operations.appendNote(db,caseId,key,reason);
    db.sql("select set_config('request.review.note_key',:key,true)").param("key",key.toString()).query().singleRow();
    return one(db.sql("update review_private.tasks set assigned_to=:assigned,priority=:priority,severity=:severity,reason_case_id=:case_id,version=version+1 where kind=:kind and resource_id=:id returning *")
      .param("assigned",assigned).param("priority",priority).param("severity",severity).param("case_id",caseId).param("kind",kind).param("id",id));
  }
}
