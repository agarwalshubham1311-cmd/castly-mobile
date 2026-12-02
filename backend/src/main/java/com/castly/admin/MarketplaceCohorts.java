package com.castly.admin;

import static com.castly.api.ActorDatabase.*;
import java.math.*;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Bounded request cohorts from the minimal booking projection, never booking budgets or messages. */
@Service
public class MarketplaceCohorts {
  static final int MAX_FACTS=100000,MIN=5;
  public record Metric(String status,Object value,String definition,String reason) {}
  static Metric unavailable(String definition,String reason){return new Metric("UNAVAILABLE",null,definition,reason);}
  static Metric count(long value,String definition){return value<MIN?new Metric("SUPPRESSED",null,definition,"Minimum cell five"):new Metric("AVAILABLE",value,definition,null);}
  static Metric rate(long numerator,long denominator,String definition,boolean unknown){
    if(unknown)return unavailable(definition,"Some legacy outcomes do not record whether acceptance preceded cancellation");
    if(denominator==0)return unavailable(definition,"No request-cohort denominator");
    if(numerator<MIN||denominator-numerator<MIN)return new Metric("SUPPRESSED",null,definition,"Numerator and complement must each meet minimum cell five");
    return new Metric("AVAILABLE",BigDecimal.valueOf(numerator).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(denominator),4,RoundingMode.HALF_EVEN),definition,null);
  }
  private static long n(Map<String,Object> row,String key){return ((Number)row.get(key)).longValue();}
  @org.springframework.beans.factory.annotation.Autowired private com.fasterxml.jackson.databind.ObjectMapper mapper;
  private static final String QUERY="""
    with bounded_facts as materialized(
      select * from marketplace_private.booking_facts where requested_at>=:from and requested_at<:until
      order by requested_at,booking_id limit 100001
    ),cohort as materialized(select * from bounded_facts where (select count(*) from bounded_facts)<=100000),
    totals as(
      select count(*) as requests,count(distinct client_id) as clients,count(distinct talent_id) as talents,
        count(*) filter(where status in('accepted','completed') or accepted_at is not null) as accepted,
        count(*) filter(where status='completed') as completed,count(*) filter(where status='declined') as declined,
        count(*) filter(where status='cancelled') as cancelled,count(*) filter(where status in('requested','accepted')) as open_outcomes,
        count(*) filter(where status='requested') as requested_pending,count(*) filter(where status='accepted') as accepted_pending,
        count(*) filter(where status='cancelled' and accepted_at is null and not complete_transition_history) as unknown_acceptance,
        count(*) filter(where (status in('accepted','completed','declined') or accepted_at is not null) and accepted_at is null and declined_at is null) as missing_response_times,
        count(*) filter(where least(accepted_at,declined_at)<requested_at) as invalid_times,
        count(*) filter(where least(accepted_at,declined_at)>=requested_at) as response_samples,
        avg(extract(epoch from(least(accepted_at,declined_at)-requested_at))) filter(where least(accepted_at,declined_at)>=requested_at) as mean_response_seconds,
        count(*) filter(where accepted_at>=requested_at) as acceptance_samples,
        avg(extract(epoch from(accepted_at-requested_at))) filter(where accepted_at>=requested_at) as mean_acceptance_seconds from cohort
    ),repeats as(
      select count(*) filter(where exists(select 1 from marketplace_private.booking_facts prior where prior.client_id=c.client_id and prior.requested_at<c.requested_at)) as repeated,
        count(*) filter(where not exists(select 1 from marketplace_private.booking_facts prior where prior.client_id=c.client_id and prior.requested_at<c.requested_at)
          and exists(select 1 from marketplace_private.booking_facts other where other.client_id=c.client_id and other.requested_at=c.requested_at and other.booking_id<>c.booking_id)) as ambiguous from cohort c
    ),category_dimensions as(
      select 'category_at_request' as dimension,coalesce(category_at_request,'UNKNOWN_REQUEST_DIMENSION') as label,count(*) as requests,
        count(*) filter(where status in('accepted','completed') or accepted_at is not null) as accepted,count(*) filter(where status='completed') as completed
      from cohort group by category_at_request having count(distinct client_id)>=5 and count(distinct talent_id)>=5 order by count(*) desc,2 limit 50
    ),region_dimensions as(
      select 'public_region_at_request' as dimension,coalesce(public_region_at_request,'UNKNOWN_REQUEST_DIMENSION') as label,count(*) as requests,
        count(*) filter(where status in('accepted','completed') or accepted_at is not null) as accepted,count(*) filter(where status='completed') as completed
      from cohort group by public_region_at_request having count(distinct client_id)>=5 and count(distinct talent_id)>=5 order by count(*) desc,2 limit 50
    ),dimensions as(select * from category_dimensions union all select * from region_dimensions),
    per_talent as(select talent_id,count(*) as requests from cohort group by talent_id),frequency as(
      select case when requests=1 then '1' when requests<5 then '2–4' when requests<10 then '5–9' else '10+' end as band,count(*) as talent_count
      from per_talent group by 1 having count(*)>=5
    ) select totals.*,repeats.*,statement_timestamp() as snapshot_at,(select count(*) from bounded_facts) as read_count,
      (select coalesce(jsonb_agg(to_jsonb(d) order by d.dimension,d.requests desc,d.label),'[]'::jsonb)::text from dimensions d) as dimensions_json,
      (select coalesce(jsonb_agg(to_jsonb(f) order by f.band),'[]'::jsonb)::text from frequency f) as frequency_json
    from totals cross join repeats
    """;
  private List<Map<String,Object>> jsonRows(Object raw){try{return mapper.readValue(raw.toString(),new com.fasterxml.jackson.core.type.TypeReference<List<Map<String,Object>>>(){});}catch(com.fasterxml.jackson.core.JsonProcessingException error){throw new IllegalStateException("Cohort projection serialization failed");}}
  public Map<String,Object> report(JdbcClient db,AnalyticsService.Period period){
    db.sql("select set_config('statement_timeout','2000',true)").query().singleRow();
    var source=one(db.sql(QUERY).param("from",period.from().atStartOfDay().atOffset(ZoneOffset.UTC)).param("until",period.until().plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC)));
    String provenance="Currently retained request creation cohorts, outcomes observed now from prospective minimal booking facts. Legacy creation/status facts are real; missing transition times and request dimensions are not reconstructed. At most100,000 facts per cohort. One SQL snapshot per request cohort; current and previous cohorts may be observed instants apart. Source projection v2; no booking amount represents Castly revenue.";
    if(n(source,"read_count")>MAX_FACTS)return Map.of("status","UNAVAILABLE","reason","Request cohort exceeds the bounded report budget; choose a shorter UTC period","provenance",provenance,"metrics",Map.of(),"dimensions",List.of());
    long total=n(source,"requests");if(total==0)return Map.of("status","EMPTY","reason","No retained request facts in this UTC cohort","provenance",provenance,"metrics",Map.of(),"dimensions",List.of(),"talent_frequency",List.of());
    boolean privateCell=n(source,"clients")<MIN||n(source,"talents")<MIN;
    var metrics=new LinkedHashMap<String,Metric>();
    metrics.put("requests",count(total,"Number of booking requests created within the selected UTC request cohort"));
    metrics.put("distinct_clients",count(n(source,"clients"),"Distinct clients with requests in this same cohort"));metrics.put("distinct_talents",count(n(source,"talents"),"Distinct talent requested in this same cohort"));
    for(String field:List.of("accepted","completed","declined","cancelled"))metrics.put(field,count(n(source,field),field.equals("accepted")?"Requests in this cohort ever accepted, including completed and timestamp-confirmed accepted-then-cancelled bookings":"Requests in this cohort currently in terminal source status "+field));
    metrics.put("requested_pending",count(n(source,"requested_pending"),"Requests in this cohort still awaiting a source decision"));metrics.put("accepted_pending",count(n(source,"accepted_pending"),"Accepted requests in this cohort with an open completion/cancellation outcome"));
    if(n(source,"unknown_acceptance")>0&&n(source,"accepted")>=MIN)metrics.put("accepted",new Metric("PARTIAL",n(source,"accepted"),"Known ever-accepted requests only","Legacy cancellations may contain unrecorded acceptance; the total acceptance rate is unavailable"));
    metrics.put("acceptance_rate",rate(n(source,"accepted"),total,"Ever-accepted requests belonging to this request cohort / all requests in this same cohort ×100",n(source,"unknown_acceptance")>0));
    for(String field:List.of("completed","declined","cancelled"))metrics.put(field+"_rate",rate(n(source,field),total,"Requests with current source status "+field+" / all requests in this same request cohort ×100",false));
    for(String kind:List.of("response","acceptance")){
      String definition=kind.equals("response")?"Mean seconds from request creation to first recorded talent acceptance/decline, only timestamp-complete responses; a client's cancellation is not a talent response":"Mean seconds from request creation to recorded acceptance, only timestamp-complete accepted requests";
      long samples=n(source,kind+"_samples");Object mean=source.get("mean_"+kind+"_seconds");
      metrics.put("mean_"+kind+"_seconds",n(source,"invalid_times")>0?unavailable(definition,"Source timing inconsistency requires investigation"):mean==null?unavailable(definition,"No reliable recorded transition timestamps"):samples<MIN?new Metric("SUPPRESSED",null,definition,"Minimum five timestamp-complete responses"):new Metric((n(source,"missing_response_times")>0||n(source,"unknown_acceptance")>0)?"PARTIAL":"AVAILABLE",mean,definition,(n(source,"missing_response_times")>0||n(source,"unknown_acceptance")>0)?"Legacy responses without timestamps are excluded, never estimated":null));
      metrics.put(kind+"_samples",count(samples,"Timestamp-complete observations contributing to "+kind+" duration"));
    }
    metrics.put("repeat_client_request_rate",n(source,"ambiguous")>0?unavailable("Cohort requests from clients with a strictly earlier recorded booking request / all cohort requests ×100","Equal creation timestamps cannot establish the historical order of first requests"):rate(n(source,"repeated"),total,"Cohort requests from clients with a strictly earlier recorded booking request / all cohort requests ×100; not lifetime repeat-customer revenue",false));
    if(privateCell)metrics.replaceAll((name,value)->new Metric("SUPPRESSED",null,value.definition(),"Cohort must contain at least five distinct clients and five distinct talent"));
    var dimensions=new ArrayList<Map<String,Object>>();
    for(var row:jsonRows(source.get("dimensions_json"))){
      var safe=new LinkedHashMap<String,Object>();safe.put("dimension",row.get("dimension"));safe.put("label",row.get("label"));safe.put("requests",count(n(row,"requests"),"Requests in this request-cohort dimension"));safe.put("accepted",count(n(row,"accepted"),"Known ever-accepted requests in this dimension; legacy unknown acceptance is not invented"));safe.put("completed",count(n(row,"completed"),"Source completed requests in this dimension"));dimensions.add(safe);
    }
    var frequency=jsonRows(source.get("frequency_json"));
    var result=new LinkedHashMap<String,Object>();result.put("status",privateCell?"SUPPRESSED":"AVAILABLE");result.put("metrics",metrics);result.put("dimensions",dimensions);result.put("talent_frequency",privateCell?List.of():frequency);result.put("provenance",provenance);
    result.put("snapshot_at",source.get("snapshot_at"));
    result.put("dimension_scope","Top50 groups per dimension, each with at least five distinct clients and five talent. Region is the public profile city captured at request creation, never a private project address. UNKNOWN_REQUEST_DIMENSION remains unknown. Counts/rates are not an inferred supply shortage or booking-value revenue.");
    result.put("observation",Map.of("request_collection_window_closed",period.until().isBefore(java.time.LocalDate.now(ZoneOffset.UTC)),"outcomes",total==0?"EMPTY":n(source,"open_outcomes")>0?"OPEN_OUTCOMES":"TERMINAL_OUTCOMES","definition","Source terminal statuses cannot reopen under the existing booking lifecycle. Accepted/requested bookings still have open outcomes; rates are current observations, not a forecast or fixed-horizon completion promise."));return result;
  }
}
