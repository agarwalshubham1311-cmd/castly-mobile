package com.castly.admin;

import static com.castly.api.ActorDatabase.*;
import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
public class RegistrationRetention {
 public record Metric(String status,Object value,String definition,String reason) {}
 static Metric retention(LocalDate registered,int horizon,LocalDate asOf,LocalDate installed,long enrolled,long retained){
  String definition="Distinct eligible consenting registrants with a qualifying action on registration UTC day +"+horizon+" / all eligible consenting registrants in that same cohort ×100; exact-day retention";
  if(!registered.plusDays(horizon).isBefore(asOf))return new Metric("UNAVAILABLE",null,definition,"IMMATURE: the entire observation UTC day has not elapsed");
  if(registered.isBefore(installed)||registered.plusDays(horizon).isBefore(asOf.minusDays(89)))return new Metric("UNAVAILABLE",null,definition,"Complete prospective or currently retained source coverage is unavailable");
  if(enrolled==0)return new Metric("UNAVAILABLE",null,definition,"No eligible consenting registration denominator");
  if(retained<5||enrolled-retained<5)return new Metric("SUPPRESSED",null,definition,"Retained and non-retained cells must each meet minimum cell five");
  return new Metric("AVAILABLE",BigDecimal.valueOf(retained).multiply(BigDecimal.valueOf(100)).divide(BigDecimal.valueOf(enrolled),4,RoundingMode.HALF_EVEN),definition,null);
 }
 private static long n(Map<String,Object> row,String key){Object v=row.get(key);return v==null?0:((Number)v).longValue();}
 public Map<String,Object> report(JdbcClient db,AnalyticsService.Period period){
  var source=rows(db.sql("""
   with cohorts as(select day,sum(value) filter(where metric='enrolled') as enrolled,sum(value) filter(where metric='activated') as activated,
    sum(value) filter(where metric='d1') as d1,sum(value) filter(where metric='d7') as d7,sum(value) filter(where metric='d30') as d30,max(updated_at) as updated_at
    from engagement_analytics.registration_cells where day between :from and :until group by day)
   select cohorts.*,d.installed_at,(statement_timestamp() at time zone 'UTC')::date as as_of_day
    from cohorts cross join engagement_analytics.definitions d order by day limit 366
   """).param("from",period.from()).param("until",period.until()));
  var points=new ArrayList<Map<String,Object>>();
  for(var row:source){
   LocalDate registered=LocalDate.parse(row.get("day").toString()),asOf=LocalDate.parse(row.get("as_of_day").toString()),installed=Instant.parse(row.get("installed_at").toString()).atOffset(ZoneOffset.UTC).toLocalDate();
   long enrolled=n(row,"enrolled");var metrics=new LinkedHashMap<String,Object>();
   metrics.put("consented_registrants",EngagementWindows.count(enrolled,"Consenting accounts enrolled on their actual registration UTC day after prospective capture began; includes non-active accounts",true));
   for(int horizon:List.of(1,7,30))metrics.put("d"+horizon,retention(registered,horizon,asOf,installed,enrolled,n(row,"d"+horizon)));
   metrics.put("activation_within_30_days",retention(registered,30,asOf,installed,enrolled,n(row,"activated")));
   // Activation is any qualifying day in the first thirty-one UTC days, not exact-day D30.
   Metric activation=(Metric)metrics.get("activation_within_30_days");metrics.put("activation_within_30_days",new Metric(activation.status(),activation.value(),"Distinct consenting registrants with any qualifying action on registration UTC days 0 through 30 / eligible consenting registrants ×100",activation.reason()));
   var point=new LinkedHashMap<String,Object>();point.put("day",registered);point.put("observed_utc_day",asOf);point.put("metrics",metrics);point.put("updated_at",row.get("updated_at"));points.add(point);
  }
  return Map.of("definition_version",1,"status",points.isEmpty()?"UNAVAILABLE":"AVAILABLE","reason",points.isEmpty()?"No prospectively captured consenting registration cohorts in this period":"Each metric separately declares maturity, coverage and suppression","series",points,"scope","Consent-at-registration subset only. Not retention or activation of all accounts. Late consent, withdrawal, re-consent after registration day and unknown legacy coverage are excluded. Registration itself is never activity.","provenance","Actual registration UTC day plus explicit actor-bound analytics consent. Synchronous minimal source flags; exact-day D1/D7/D30; complete UTC observation days only. Withdrawal and account deletion remove denominators and numerators. Source events remain under inherited 90-day retention; expired or unproven historical metrics are unavailable.");
 }
}
