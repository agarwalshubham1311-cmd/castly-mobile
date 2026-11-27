package com.castly.admin;

import static com.castly.api.ActorDatabase.*;
import java.time.*;
import java.util.*;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AnalyticsService {
  public static final int MIN_CELL=5;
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
    return Map.of("period",period,"timezone","UTC","semantics","Current state of entities CREATED in each UTC cohort; reclassified on status changes. Not historical snapshots or active-user activity.","minimum_cell",MIN_CELL,"cells",current,"previous_cells",previous,"observed_at",Instant.now(),"provenance","Trigger-maintained v1 operational projection; transactionally updated; installation backfill covers current facts only.","unavailable",List.of("DAU/WAU/MAU and behavioral retention: no new qualifying activity contract","MRR/ARR/revenue/tax/fees/refunds/settlement: verified currency amounts unavailable","Response times and historical acceptance cohorts before migration: unavailable","SLA compliance: no configured contractual targets"));
  }
  public static String csvCell(Object value){
    String s=value==null?"":value.toString();
    if(s.matches("(?s)^[\\s]*[=+@\\-].*")||s.startsWith("\t")||s.startsWith("\r"))s="'"+s;
    return "\""+s.replace("\"","\"\"")+"\"";
  }
  public Map<String,Object> export(JdbcClient db,String report,Period period){
    if(!List.of("marketplace","finance").contains(report)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Export is not installed for this report family");
    var cells=cells(db,report,period);
    if(cells.size()>1000) throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Narrow the export period");
    StringBuilder csv=new StringBuilder("day,kind,status,value,suppressed,updated_at\r\n");
    for(var row:cells){var fields=new ArrayList<String>();for(String key:List.of("day","kind","status","value","suppressed","updated_at")) fields.add(csvCell(row.get(key)));csv.append(String.join(",",fields)).append("\r\n");}
    var audit=one(db.sql("insert into admin_private.report_exports(report,from_day,until_day,row_count) values(:report,:from,:until,:rows) returning id,expires_at").param("report",report).param("from",period.from()).param("until",period.until()).param("rows",cells.size()));
    return Map.of("id",audit.get("id"),"expires_at",audit.get("expires_at"),"filename","castly-"+report+"-"+period.from()+".csv","csv",csv.toString(),"note","Immediate bounded download only; no server-stored file or reusable URL. Downloaded copies cannot be remotely expired.");
  }
}
