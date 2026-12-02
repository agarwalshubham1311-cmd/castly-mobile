package com.castly.subscription;

import static com.castly.api.ActorDatabase.*;
import com.castly.api.ActorDatabase;
import java.util.*;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Durable processing metadata only. No purchase token, provider body or free-text error is stored. */
@Service
public class BillingProcessing {
  private final ActorDatabase actors;
  private final boolean enabled;
  public BillingProcessing(ActorDatabase actors,@Value("${castly.billing.operations-enabled:false}") boolean enabled){this.actors=actors;this.enabled=enabled;}
  public boolean enabled(){return enabled;}
  record Ticket(UUID id,UUID attempt,boolean complete){}
  private static void bind(JdbcClient db,UUID id,UUID attempt){
    db.sql("select set_config('castly.billing.source','google',true),set_config('castly.billing.operation',:id,true),set_config('castly.billing.attempt',:attempt,true)")
      .param("id",id.toString()).param("attempt",attempt.toString()).query().singleRow();
  }
  private Ticket start(UUID actor,String kind,String requestKey,String providerRef,String digest){
    return actors.as(actor,db->{
      UUID id=UUID.randomUUID(),attempt=UUID.randomUUID();bind(db,id,attempt);
      db.sql("select pg_advisory_xact_lock(hashtextextended(:key,7201))").param("key",requestKey).query().singleRow();
      var found=rows(db.sql("select * from billing_private.processing where request_key=:key for update").param("key",requestKey));
      if(found.isEmpty()){
        db.sql("insert into billing_private.processing(id,attempt_id,request_key,kind,subject_user,provider_ref,payload_digest) values(:id,:attempt,:key,:kind,:actor,:ref,:digest)")
          .param("id",id).param("attempt",attempt).param("key",requestKey).param("kind",kind).param("actor",actor).param("ref",providerRef).param("digest",digest).update();
      }else{
        var prior=found.getFirst();id=UUID.fromString(prior.get("id").toString());
        if(!db.sql("select pg_try_advisory_xact_lock(hashtextextended(:id,7202))").param("id",id.toString()).query(Boolean.class).single())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Billing event is already processing; retry later");
        if(!kind.equals(prior.get("kind"))||!providerRef.equals(prior.get("provider_ref"))||!digest.equals(prior.get("payload_digest")))throw new ResponseStatusException(HttpStatus.CONFLICT,"Billing event identifier was reused");
        bind(db,id,UUID.fromString(prior.get("attempt_id").toString()));
        if("SUCCEEDED".equals(prior.get("state"))||"TERMINAL_FAILURE".equals(prior.get("state"))){
          append(db,"DUPLICATE","ALREADY_FINAL");return new Ticket(id,UUID.fromString(prior.get("attempt_id").toString()),true);
        }
        if("STARTED".equals(prior.get("state"))&&db.sql("select lease_until>clock_timestamp() from billing_private.processing where id=:id").param("id",id).query(Boolean.class).single())
          throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Billing event is already processing; retry later");
        bind(db,id,attempt);
        db.sql("update billing_private.processing set state='STARTED',attempt_id=:attempt,attempts=attempts+1,subject_user=coalesce(subject_user,:actor) where id=:id").param("attempt",attempt).param("actor",actor).param("id",id).update();
      }
      bind(db,id,attempt);append(db,"STARTED","PROCESSING");return new Ticket(id,attempt,false);
    });
  }
  private static void append(JdbcClient db,String event,String code){
    db.sql("insert into billing_private.processing_events(operation_id,attempt_id,event,code) values(current_setting('castly.billing.operation')::uuid,current_setting('castly.billing.attempt')::uuid,:event,:code)")
      .param("event",event).param("code",code).update();
  }
  public void observe(JdbcClient db,String event,String code){
    if(!enabled)return;
    String operation=db.sql("select current_setting('castly.billing.operation',true)").query(String.class).optional().orElse("");
    if(operation!=null&&!operation.isBlank())append(db,event,code);
  }
  private static void finish(JdbcClient db,Ticket ticket,String state,String code){
    bind(db,ticket.id(),ticket.attempt());
    int changed=db.sql("update billing_private.processing set state=:state,outcome_code=:code where id=:id and attempt_id=:attempt and state='STARTED'")
      .param("state",state).param("code",code).param("id",ticket.id()).param("attempt",ticket.attempt()).update();
    if(changed>0)append(db,state,code);
  }
  static String[] failure(RuntimeException error){
    if(error instanceof DataAccessException)return new String[]{"UNCERTAIN","DATABASE_OUTCOME_UNKNOWN"};
    if(error instanceof ResponseStatusException status){
      int code=status.getStatusCode().value();
      if(code==503||code==502||code==504||code==429)return new String[]{"RETRYABLE_FAILURE","PROVIDER_UNAVAILABLE"};
      if(code==400||code==422)return new String[]{"TERMINAL_FAILURE","SOURCE_INVALID"};
      if(code==403)return new String[]{"TERMINAL_FAILURE","AUTHORIZATION_DENIED"};
      if(code==409)return new String[]{"TERMINAL_FAILURE","SOURCE_CONFLICT"};
    }
    return new String[]{"UNCERTAIN","INTERNAL_OUTCOME_UNKNOWN"};
  }
  public <T>T execute(UUID actor,String kind,String key,String providerRef,String digest,Function<JdbcClient,T> work){
    if(!enabled)return actors.as(actor,work);
    if(org.springframework.transaction.support.TransactionSynchronizationManager.isActualTransactionActive())throw new IllegalStateException("Billing processing requires an independent transaction boundary");
    Ticket ticket=start(actor,kind,key,providerRef,digest);if(ticket.complete())return null;
    try{return actors.as(actor,db->{bind(db,ticket.id(),ticket.attempt());
      boolean locked=db.sql("select pg_try_advisory_xact_lock(hashtextextended(:id,7202))").param("id",ticket.id().toString()).query(Boolean.class).single();
      boolean current=locked&&db.sql("select exists(select 1 from billing_private.processing where id=:id and attempt_id=:attempt and state='STARTED')").param("id",ticket.id()).param("attempt",ticket.attempt()).query(Boolean.class).single();
      if(!current)throw new ResponseStatusException(HttpStatus.CONFLICT,"Billing processing attempt changed; retry safely");
      T result=work.apply(db);finish(db,ticket,"SUCCEEDED","VERIFIED_PROCESSING");return result;});}
    catch(RuntimeException original){
      var outcome=failure(original);
      try{actors.as(actor,db->{finish(db,ticket,outcome[0],outcome[1]);return null;});}
      catch(RuntimeException recordingFailure){org.slf4j.LoggerFactory.getLogger(BillingProcessing.class).warn("Billing processing outcome recording unavailable; durable lease requires review");}
      throw original;
    }
  }
}
