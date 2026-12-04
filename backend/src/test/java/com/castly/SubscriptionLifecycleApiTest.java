package com.castly;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class SubscriptionLifecycleApiTest extends M734TestSupport {
 @Test void financeReceivesOnlyBoundedAggregateLifecycleWhileAnalystAndOrdinaryAccountAreDenied() throws Exception {
  String finance=login(35), analyst=login(34);var day=LocalDate.of(2001,7,17);
  owner("insert into auth.users(id) select ('77810000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid from generate_series(1,5)i; do $$declare r record;begin for r in select ('77810000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid id from generate_series(1,5)i loop perform subscription_analytics.observe('api-renew:'||r.id,'RENEWAL_OBSERVED','UNKNOWN',r.id,'2001-07-17');end loop;end$$;");
  String path="/analytics/finance?from="+day+"&until="+day;
  var body=object(api("GET",path,35,finance,null).andExpect(status().isOk()));
  assertTrue(body.containsKey("subscription_lifecycle"));
  var report=(Map<?,?>)body.get("subscription_lifecycle");assertEquals("subscription.lifecycle.v1",report.get("definition_version"));
  var rows=(List<?>)report.get("cohorts");assertEquals(1,rows.size());var renewal=(Map<?,?>)rows.getFirst();assertEquals("AVAILABLE",renewal.get("availability"));assertEquals(5,((Number)renewal.get("grants")).intValue());assertEquals(5,((Number)renewal.get("owners")).intValue());
  var metrics=(Map<?,?>)report.get("metrics");for(String key:List.of("paid_churn","paid_retention","free_to_paid_conversion","verified_paid_subscribers")){
   var m=(Map<?,?>)metrics.get(key);assertEquals("UNAVAILABLE",m.get("status"));assertNull(m.get("value"));
  }
  String encoded=json.writeValueAsString(report);assertFalse(encoded.contains("user_ref"));assertFalse(encoded.contains("token_hash"));assertFalse(encoded.contains("provider_order_id"));
  api("GET",path,34,analyst,null).andExpect(status().isForbidden());api("GET",path,1,finance,null).andExpect(status().isForbidden());
 }
 @Test void concurrentRestrictedSourceGrantsRemainOneOwnerAndRollbackDoesNotLeakIdentityOrAccess() throws Exception {
  var actor=UUID.fromString("77810000-0000-0000-0000-000000000099");
  owner("insert into auth.users(id) values('"+actor+"');");
  var start=new java.util.concurrent.CountDownLatch(1);
  try(var workers=java.util.concurrent.Executors.newFixedThreadPool(2)){
   var futures=new ArrayList<java.util.concurrent.Future<Integer>>();
   for(int n=0;n<2;n++){final int index=n;futures.add(workers.submit(()->{start.await();return data.as(actor,db->{
    db.sql("select set_config('castly.subscription_verified','yes',true)").query(String.class).single();
    return db.sql("insert into public.subscription_grants(user_id,entitlement,source,source_key,expires_at) values(:u,'creator_pro','google_play',:k,clock_timestamp()+interval '45 days')").param("u",actor).param("k","synthetic-concurrent-lifecycle-"+index).update();
   });}));}
   start.countDown();for(var future:futures)assertEquals(1,future.get(20,java.util.concurrent.TimeUnit.SECONDS).intValue());
  }
  owner("do $$begin if (select count(*) from subscription_analytics.spans where user_ref='"+actor+"')<>2 or (select sum(delta) from subscription_analytics.owner_edges where user_ref='"+actor+"' and classification='ALL_ACCESS' and day<=current_date)<>1 then raise exception 'Concurrent subscription owners diverged';end if;end$$;");
  assertThrows(IllegalStateException.class,()->data.as(actor,db->{
   db.sql("select set_config('castly.subscription_verified','yes',true)").query(String.class).single();
   db.sql("insert into public.subscription_grants(user_id,entitlement,source,source_key,expires_at) values(:u,'creator_pro','google_play','synthetic-lifecycle-rollback',clock_timestamp()+interval '80 days')").param("u",actor).update();throw new IllegalStateException("Synthetic transaction rollback");
  }));
  owner("do $$begin if exists(select 1 from public.subscription_grants where source_key='synthetic-lifecycle-rollback') or (select count(*) from subscription_analytics.spans where user_ref='"+actor+"')<>2 then raise exception 'Rolled-back source escaped transaction';end if;end$$;");
  assertTrue(data.as(null,db->db.sql("select private.request_user_id() is null and not exists(select 1 from subscription_analytics.spans) and not exists(select 1 from subscription_analytics.observation_cells)").query(Boolean.class).single()).booleanValue());
 }

}
