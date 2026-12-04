package com.castly.admin;

import static com.castly.api.ActorDatabase.*;
import java.time.*;
import java.util.*;
import java.math.BigDecimal;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AnalyticsService {
  public static final int MIN_CELL=5;
  @org.springframework.beans.factory.annotation.Autowired private MarketplaceCohorts marketplace;
  @org.springframework.beans.factory.annotation.Autowired private MarketplaceSupply supply;
  @org.springframework.beans.factory.annotation.Autowired private EngagementWindows engagement;
  @org.springframework.beans.factory.annotation.Autowired private RegistrationRetention retention;
  @org.springframework.beans.factory.annotation.Autowired private ExecutiveInventory executive;
  @org.springframework.beans.factory.annotation.Autowired private LifecycleAnalytics lifecycle;
  @org.springframework.beans.factory.annotation.Autowired private SubscriptionLifecycleAnalytics subscriptions;
  @org.springframework.beans.factory.annotation.Autowired private com.fasterxml.jackson.databind.ObjectMapper mapper;
  private Map<String,Object> bounded(Map<String,Object> result){try{if(mapper.writeValueAsBytes(result).length>240000)throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Report exceeds the safe response budget; choose a shorter period");return result;}catch(com.fasterxml.jackson.core.JsonProcessingException error){throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Report serialization unavailable");}}
  public record Period(LocalDate from,LocalDate until) {
    public Period {
      if(from==null||until==null||until.isBefore(from)||until.isAfter(LocalDate.now(ZoneOffset.UTC))||java.time.temporal.ChronoUnit.DAYS.between(from,until)>365) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Choose an ordered UTC range of at most 366 days ending today or earlier");
    }
    Period previous(){long n=java.time.temporal.ChronoUnit.DAYS.between(from,until)+1;return new Period(from.minusDays(n),from.minusDays(1));}
  }
  public static String permission(String report){return switch(report){case "marketplace","executive","growth","engagement","trust","operations" -> "analytics.read";case "finance" -> "finance.read";default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Unsupported report");};}
  public List<Map<String,Object>> cells(JdbcClient db,String report,Period period){
    permission(report);
    return rows(db.sql("select day,kind,status,case when sum(value)>=5 then sum(value) else null end as value,sum(value)<5 as suppressed,max(updated_at) as updated_at from admin_private.metric_cells where day between :from and :until and "+(switch(report){case "finance" -> "kind in('subscription','grant')";case "marketplace" -> "kind in('booking','talent')";case "growth" -> "kind in('account','talent','verification')";case "engagement" -> "kind='engagement'";case "trust" -> "kind in('verification','report','dispute','appeal','investigation','restriction')";case "operations" -> "kind in('case','investigation','dispute','report')";default -> "kind not in('subscription','grant')";})+" group by day,kind,status order by day,kind,status limit 1001").param("from",period.from()).param("until",period.until()));
  }
  public Map<String,Object> report(JdbcClient db,String report,Period period){
    var current=cells(db,report,period);var previous=cells(db,report,period.previous());
    if(current.size()>1000||previous.size()>1000) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Too many metric cells; narrow the range");
    var result=new LinkedHashMap<String,Object>(Map.of("period",period,"timezone","UTC","semantics","Current state of entities CREATED in each UTC cohort; reclassified on status changes. Engagement cells instead use ACTIVITY day and distinct consented pseudonyms with qualifying actions. Neither is a historical state snapshot or proof of unique humans.","minimum_cell",MIN_CELL,"cells",current,"previous_cells",previous,"series",Map.of("weekly",group(current,false),"monthly",group(current,true)),"observed_at",Instant.now(),"provenance","Trigger-maintained v1 operational projection; transactionally updated; installation backfill covers current facts only.","unavailable",List.of("Registration-retention metrics require prospective consent-at-registration coverage and mature observation days; daily actors count distinct consented pseudonyms with recorded search/profile/save/request/accept/message/complete actions; excludes activation, token refresh, notifications and workers; not proof of unique humans","MRR/ARR/revenue/tax/fees/refunds/settlement: verified currency amounts unavailable","Response times and historical acceptance cohorts before migration: unavailable","Source-specific contractual SLAs are unavailable; versioned support targets are internal and available on authorized case drill-downs")));
    result.put("inventory",report.equals("executive") || report.equals("growth") ? rows(db.sql("select kind,status,case when value>=5 then value else null end as value,value<5 as suppressed,updated_at from admin_private.ops_totals where kind in('account','talent') order by kind,status limit 32")) : List.of());
    result.put("inventory_scope","Current lifetime account-role and talent-publication inventory, independent of the selected creation period; minimum cell five. Counts are profiles/accounts, not active users or unique verified talent.");
    if((report.equals("executive")||report.equals("growth"))&&executive.enabled()){result.put("executive_inventory",executive.report(db));result.put("previous_period",period.previous());result.put("registration_retention",retention.report(db,period));result.put("previous_registration_retention",retention.report(db,period.previous()));}
    if(report.equals("marketplace")){result.put("request_cohort",marketplace.report(db,period));result.put("previous_request_cohort",marketplace.report(db,period.previous()));result.put("supply_demand",supply.report(db,period));result.put("previous_supply_demand",supply.report(db,period.previous()));}
    if(report.equals("engagement")){result.put("engagement_windows",engagement.report(db,period));result.put("registration_retention",retention.report(db,period));}
    if((report.equals("trust")||report.equals("operations"))&&lifecycle.enabled())result.put("lifecycle_timing",lifecycle.report(db,period,LifecycleAnalytics.KINDS,""));
    if(report.equals("finance")){result.put("financial_contract",VerifiedFinancialCalculations.availabilityContract());if(subscriptions.enabled())result.put("subscription_lifecycle",subscriptions.report(db,period));}
    return bounded(result);
  }
  public static List<Map<String,Object>> group(List<Map<String,Object>> cells,boolean monthly){
    var groups=new TreeMap<String,Map<String,Object>>();
    for(var cell:cells){
      // Daily distinct actors cannot be added into weekly/monthly distinct-user metrics.
      if("engagement".equals(cell.get("kind"))) continue;
      LocalDate day=LocalDate.parse(cell.get("day").toString());
      LocalDate bucket=monthly?day.withDayOfMonth(1):day.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
      String key=bucket+"/"+cell.get("kind")+"/"+cell.get("status");
      var grouped=groups.computeIfAbsent(key,k->{var m=new LinkedHashMap<String,Object>();m.put("day",bucket.toString());m.put("kind",cell.get("kind"));m.put("status",cell.get("status"));m.put("value",BigDecimal.ZERO);m.put("updated_at",cell.get("updated_at"));m.put("suppressed",false);return m;});
      if(Boolean.TRUE.equals(cell.get("suppressed"))||cell.get("value")==null){grouped.put("suppressed",true);grouped.put("value",null);}
      else if(!Boolean.TRUE.equals(grouped.get("suppressed")))grouped.put("value",((BigDecimal)grouped.get("value")).add(new BigDecimal(cell.get("value").toString())));
    }
    return new ArrayList<>(groups.values());
  }
  public static String csvCell(Object value){
    String s=value==null?"":value.toString();
    if(s.matches("(?s)^[\\s]*[=+@\\-].*")||s.startsWith("\t")||s.startsWith("\r"))s="'"+s;
    return "\""+s.replace("\"","\"\"")+"\"";
  }
  public Map<String,Object> export(JdbcClient db,String report,Period period){
    var cells=cells(db,report,period);
    if(cells.size()>1000) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Narrow the export period");
    StringBuilder csv=new StringBuilder("day,kind,status,value,suppressed,updated_at\r\n");
    for(var row:cells){var fields=new ArrayList<String>();for(String key:List.of("day","kind","status","value","suppressed","updated_at")) fields.add(csvCell(row.get(key)));csv.append(String.join(",",fields)).append("\r\n");}
    var audit=one(db.sql("insert into admin_private.report_exports(report,from_day,until_day,row_count) values(:report,:from,:until,:rows) returning id,expires_at").param("report",report).param("from",period.from()).param("until",period.until()).param("rows",cells.size()));
    return bounded(Map.of("id",audit.get("id"),"expires_at",audit.get("expires_at"),"filename","castly-"+report+"-"+period.from()+".csv","csv",csv.toString(),"note","Immediate bounded download only; no server-stored file or reusable URL. Downloaded copies cannot be remotely expired."));
  }
}
