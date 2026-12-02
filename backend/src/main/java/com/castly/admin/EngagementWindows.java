package com.castly.admin;

import static com.castly.api.ActorDatabase.*;
import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Only anonymous, sharded cells cross this service's database boundary. */
@Service
public class EngagementWindows {
  public record Value(String status,Object value,String definition,String reason) {}
  static Value count(long value,String definition,boolean covered){
    return value<5?new Value("SUPPRESSED",null,definition,"Minimum cell five"):
      new Value(covered?"AVAILABLE":"PARTIAL",value,definition,covered?null:"Window predates prospective coverage or retained source coverage");
  }
  static Value returning(long count,long total,String definition,boolean covered){
    if(count<5||total-count<5)return new Value("SUPPRESSED",null,definition,"Returning and non-returning cells must each contain at least five subjects");
    return count(count,definition,covered);
  }
  static Value frequency(long days,long actors,String definition,boolean covered){
    if(actors<5)return new Value("SUPPRESSED",null,definition,"Minimum cell five");
    return new Value(covered?"AVAILABLE":"PARTIAL",BigDecimal.valueOf(days).divide(BigDecimal.valueOf(actors),4,RoundingMode.HALF_EVEN),definition,covered?null:"Window predates complete prospective coverage");
  }
  private static long n(Map<String,Object> row,String key){Object value=row.get(key);return value==null?0:((Number)value).longValue();}
  public Map<String,Object> report(JdbcClient db,AnalyticsService.Period period){
    var source=rows(db.sql("""
      with days as(select generate_series(cast(:from as date),cast(:until as date),interval '1 day')::date as day),
      windows as(select end_day,
       sum(value) filter(where metric='weekly_actors') as weekly,
       sum(value) filter(where metric='monthly_actors') as monthly,
       sum(value) filter(where metric='weekly_returning') as weekly_returning,
       sum(value) filter(where metric='monthly_returning') as monthly_returning,
       sum(value) filter(where metric='weekly_qualifying_days') as week_days,
       sum(value) filter(where metric='monthly_qualifying_days') as month_days,max(updated_at) as updated_at
       from engagement_analytics.window_cells where end_day between :from and :until group by end_day),
      daily as(select day,sum(value) as daily,max(updated_at) as daily_updated from admin_private.metric_cells
       where day between :from and :until and kind='engagement' and status='qualifying_daily_actors' group by day)
      select days.day,daily.daily,windows.*,daily.daily_updated,d.installed_at,statement_timestamp() as snapshot_at
       from days cross join engagement_analytics.definitions d left join windows on windows.end_day=days.day left join daily using(day)
       order by days.day limit 366
      """).param("from",period.from()).param("until",period.until()));
    var result=new ArrayList<Map<String,Object>>();
    for(var row:source){
      LocalDate day=LocalDate.parse(row.get("day").toString());
      LocalDate installed=Instant.parse(row.get("installed_at").toString()).atOffset(ZoneOffset.UTC).toLocalDate();
      // Phase 6's source retention remains 90 days. Never certify complete windows beyond it.
      LocalDate retained=LocalDate.now(ZoneOffset.UTC).minusDays(89);
      boolean week=!day.minusDays(6).isBefore(installed.plusDays(1))&&!day.minusDays(6).isBefore(retained);
      boolean month=!day.minusDays(29).isBefore(installed.plusDays(1))&&!day.minusDays(29).isBefore(retained);
      boolean daily=!day.isBefore(installed.plusDays(1))&&!day.isBefore(retained);
      var metrics=new LinkedHashMap<String,Value>();
      metrics.put("dau",count(n(row,"daily"),"Distinct consented pseudonyms with a qualifying action on this UTC day",daily));
      metrics.put("wau",count(n(row,"weekly"),"Distinct qualifying pseudonyms in inclusive UTC [day−6,day]; exact union, never sum of DAU",week));
      metrics.put("mau",count(n(row,"monthly"),"Distinct qualifying pseudonyms in inclusive UTC [day−29,day]; exact union",month));
      metrics.put("weekly_returning",returning(n(row,"weekly_returning"),n(row,"weekly"),"Distinct pseudonyms with qualifying actions on at least two different UTC days in the seven-day window",week));
      metrics.put("monthly_returning",returning(n(row,"monthly_returning"),n(row,"monthly"),"Distinct pseudonyms with qualifying actions on at least two different UTC days in the thirty-day window",month));
      metrics.put("weekly_frequency",frequency(n(row,"week_days"),n(row,"weekly"),"Qualifying subject-days divided by distinct seven-day actors",week));
      metrics.put("monthly_frequency",frequency(n(row,"month_days"),n(row,"monthly"),"Qualifying subject-days divided by distinct thirty-day actors",month));
      var output=new LinkedHashMap<String,Object>();output.put("day",day);output.put("metrics",metrics);output.put("updated_at",row.get("updated_at"));output.put("snapshot_at",row.get("snapshot_at"));result.add(output);
    }
    return Map.of("definition_version",1,"series",result,"scope","Consented pseudonyms, not unique humans or all registered users. Seven qualifying search/profile/save/request/accept/message/complete actions only. Registration, JWT refresh, workers and notification delivery are excluded.","provenance","Synchronous presence projection v1. Duplicate actions/day do not add actors. Late retained source events and consent withdrawal update every affected rolling window transactionally. Historical windows are PARTIAL when complete coverage is unproven; source purge removes affected contributions. No subject keys are returned.");
  }
}
