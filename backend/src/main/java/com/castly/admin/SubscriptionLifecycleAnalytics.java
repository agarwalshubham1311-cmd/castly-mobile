package com.castly.admin;

import static com.castly.api.ActorDatabase.rows;
import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/** Finance-authorized, minimum-cell-protected source observations, never inferred paid revenue. */
@Service
public class SubscriptionLifecycleAnalytics {
 @Value("${castly.admin.subscription-analytics-enabled:false}") private boolean enabled;
 public boolean enabled(){return enabled;}
 public record Metric(String status,Object value,String definition,String reason) {}
 static final int MIN=5;
 static boolean visible(long records,long owners){return records>=MIN && owners>=MIN;}
 static Metric unavailable(String definition){return new Metric("UNAVAILABLE",null,definition,"Verified consideration and complete paid lifecycle relationships are not retained; access is not evidence of payment.");}
 static String retentionAvailability(LocalDate day,LocalDate today,long entrants,long retained){if(!day.plusDays(30).isBefore(today))return "UNAVAILABLE";return entrants>=MIN && retained>=MIN && entrants-retained>=MIN?"AVAILABLE":"SUPPRESSED";}
 static BigDecimal percent(long numerator,long denominator){return denominator==0?null:BigDecimal.valueOf(numerator).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(denominator),4,RoundingMode.HALF_EVEN);}
 static Map<String,Object> row(Object... fields){var r=new LinkedHashMap<String,Object>();for(int i=0;i<fields.length;i+=2)r.put(fields[i].toString(),fields[i+1]);return r;}
 static long number(Object value){return new BigDecimal(value.toString()).longValueExact();}
 public Map<String,Object> report(JdbcClient db,AnalyticsService.Period period){
  if(!enabled)return Map.of("status","DISABLED","definition_version","subscription.lifecycle.v1");
  if(!db.sql("select private.admin_permission('finance.read')").query(Boolean.class).single())throw new ResponseStatusException(HttpStatus.FORBIDDEN,"Finance permission required");
  db.sql("select set_config('statement_timeout','2000',true)").query(String.class).single();
  var today=LocalDate.now(ZoneOffset.UTC);
  LocalDate installed=db.sql("select (installed_at at time zone 'UTC')::date from subscription_analytics.definitions where version=1").query(LocalDate.class).single();
  var cohorts=new ArrayList<Map<String,Object>>();
  for(var source:rows(db.sql("select day,event,classification,sum(records) records,sum(owners) owners from subscription_analytics.observation_cells where day between :from and :until group by day,event,classification union all select day,'GRANT_EXPIRATION',classification,sum(records),sum(owners) from subscription_analytics.expiry_cells where day between :from and :until and day<(statement_timestamp() at time zone 'UTC')::date group by day,classification order by day,event,classification limit 1001").param("from",period.from()).param("until",period.until()))){
   long records=number(source.get("records")),owners=number(source.get("owners"));boolean show=visible(records,owners);
   cohorts.add(row("day",source.get("day"),"event",source.get("event"),"classification",source.get("classification"),"grants",show?records:null,"owners",show?owners:null,"availability",show?(source.get("day").toString().equals(today.toString())?"PARTIAL":"AVAILABLE"):"SUPPRESSED","definition","Distinct source observations/relationships (grants field) and distinct owners within this UTC day/event/classification only; not paid subscribers. GRANT_EXPIRATION counts natural-expiry grants observed prospectively; marker observations are not proven unique periods."));
  }
  if(cohorts.size()>1000)throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Narrow the lifecycle cohort range");
  var inventory=new ArrayList<Map<String,Object>>();
  for(String classification:List.of("LEGACY","UNKNOWN","YEAR_ONE_PROMOTIONAL")){
   long owners=db.sql("select inventory_private.current_count(:metric,statement_timestamp())").param("metric","membership."+classification).query(Long.class).single();
   inventory.add(row("classification",classification,"grants",null,"owners",owners>=MIN?owners:null,"availability",owners>=MIN?"AVAILABLE":"SUPPRESSED","definition","Current distinct owners with active creator access in this classification; independent of selected period. Overlapping classifications must not be summed. No grant-stock count is inferred."));
  }
  for(String classification:List.of("PAID_VERIFIED","TRIAL","COMPLIMENTARY"))inventory.add(row("classification",classification,"grants",null,"owners",null,"availability","UNAVAILABLE","definition","No approved independent classification source; unknown access is not classified as paid, trial or complimentary."));
  var trends=new ArrayList<Map<String,Object>>();
  var series=rows(db.sql("with days as(select generate_series(least(:from::date,:installed::date),:until::date,interval '1 day')::date as day),d as(select day,sum(delta) delta from subscription_analytics.trend_cells where classification='ALL_ACCESS' and day<=:until group by day),running as(select days.day,sum(coalesce(d.delta,0)) over(order by days.day) owners from days left join d using(day)) select * from running where day>=:from order by day").param("from",period.from()).param("until",period.until()).param("installed",installed));
  for(var source:series){LocalDate day=LocalDate.parse(source.get("day").toString());long owners=number(source.get("owners"));boolean current=day.equals(today);if(current)owners=db.sql("select inventory_private.current_count('active_creator_access',statement_timestamp())").query(Long.class).single();String availability=day.isBefore(installed)?"UNAVAILABLE":owners<MIN?"SUPPRESSED":day.equals(installed)||current?"PARTIAL":"AVAILABLE";trends.add(row("day",day,"owners",availability.equals("UNAVAILABLE")||availability.equals("SUPPRESSED")?null:owners,"availability",availability,"definition","Distinct observed access owners at completed UTC day end; overlapping grant intervals are unioned. Installation day is partial; today uses current source stock. No historical access before installation is reconstructed."));}
  var retention=new ArrayList<Map<String,Object>>();
  for(var source:rows(db.sql("select day,sum(entrants) entrants,sum(retained) retained from subscription_analytics.retention_cells where day between :from and :until group by day order by day").param("from",period.from()).param("until",period.until()))){LocalDate day=LocalDate.parse(source.get("day").toString());long entrants=number(source.get("entrants")),retained=number(source.get("retained"));String availability=retentionAvailability(day,today,entrants,retained);boolean show=availability.equals("AVAILABLE");retention.add(row("day",day,"entrants",show?entrants:null,"retained",show?retained:null,"retention_percent",show?percent(retained,entrants):null,"availability",availability,"definition","D30 observed access retention: first prospectively observed non-baseline access entrants retaining access at UTC day 30 end / same entrants. Baseline accounts excluded; not paid retention or qualifying activity. Both outcome cells require five owners; full observation day required."));}
  var metrics=new LinkedHashMap<String,Metric>();
  for(String name:List.of("paid_churn","paid_retention","free_to_paid_conversion","verified_paid_subscribers"))metrics.put(name,unavailable(name));
  return row("definition_version","subscription.lifecycle.v1","status","AVAILABLE","period",period,"observed_at",Instant.now(),"scope","Restricted finance aggregate observations; retained source state and prospective access spans; UTC; minimum cell five. No subject-level records.","provenance","Verified Google processing events and replacement relationships; subscription event ledger; approved membership-provenance projection; versioned subscription_analytics v1. Historical markers retained separately from prospectively unique provider periods.","metrics",metrics,"cohorts",cohorts,"membership_inventory",inventory,"access_trends",trends,"retention_cohorts",retention,"limitations",List.of("Unknown monetary consideration is never zero; financial metrics require independent verified currency facts.","Cancellation means a recorded cancelled state; auto-renew false alone is not cancellation. Expiration cohorts cover completed days only.","Access spans begin at installation/observation, preserve observed gaps and do not fabricate earlier provider timestamps. D30 is access retention, not paid churn.","Classification inventories may overlap; daily owner counts must not be added to obtain period unique owners. Marker observations do not establish historical renewal-period uniqueness."));
 }
}
