package com.castly.admin;

import static com.castly.api.ActorDatabase.*;
import java.math.*;
import java.time.ZoneOffset;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Current inventory denominator, not historical availability or an inferred marketplace shortage. */
@Service
public class MarketplaceSupply {
  private static final String QUERY="""
    with stock as materialized(
      select category_id,public_region,hidden_until from marketplace_private.supply_facts where published
      order by talent_id limit 100001
    ),requests as materialized(
      select category_at_request,public_region_at_request,client_id,talent_id from marketplace_private.booking_facts
      where requested_at>=:from and requested_at<:until order by requested_at,booking_id limit 100001
    ),valid as(select (select count(*) from stock)<=100000 and (select count(*) from requests)<=100000 as ok),
    supply as(
      select 'category' as dimension,category_id as label,count(*) as talent_count from stock
      where hidden_until<=statement_timestamp() group by category_id
      union all
      select 'public_region',public_region,count(*) from stock where hidden_until<=statement_timestamp() group by public_region
    ),demand as(
      select 'category' as dimension,category_at_request as label,count(*) as requests,count(distinct client_id) as clients,count(distinct talent_id) as talents
      from requests where category_at_request is not null group by category_at_request
      union all
      select 'public_region',public_region_at_request,count(*),count(distinct client_id),count(distinct talent_id)
      from requests where public_region_at_request is not null group by public_region_at_request
    ),joined as(
      select coalesce(s.dimension,d.dimension) as dimension,coalesce(s.label,d.label) as label,
        coalesce(s.talent_count,0) as talent_count,coalesce(d.requests,0) as requests,
        coalesce(d.clients,0) as clients,coalesce(d.talents,0) as requested_talents
      from supply s full join demand d using(dimension,label)
    ) select j.*,v.ok,statement_timestamp() as snapshot_at from valid v left join joined j on v.ok
    order by j.dimension,j.label limit 101
    """;
  public Map<String,Object> report(JdbcClient db,AnalyticsService.Period period){
    db.sql("select set_config('statement_timeout','2000',true)").query().singleRow();
    var source=rows(db.sql(QUERY).param("from",period.from().atStartOfDay().atOffset(ZoneOffset.UTC)).param("until",period.until().plusDays(1).atStartOfDay().atOffset(ZoneOffset.UTC)));
    var result=new LinkedHashMap<String,Object>();
    result.put("definition","Demand intensity = requests CREATED in the selected UTC cohort with the captured category or public profile region / CURRENT eligible published talent in that same label. The denominator is observed now, not historical stock, days available, capacity or shortage. Prior-period demand uses the same current-stock reference; category/region moves are not reconstructed.");
    result.put("provenance","marketplace.supply.v1 and booking-facts.v2, one SQL snapshot, public profile city only. Profile publication, moves, deletions and discovery restriction expiry are effective at observation. No private project addresses, individual IDs, behavioral facts or money.");
    result.put("from",period.from());result.put("until",period.until());result.put("rows",List.of());
    if(source.size()>100 || source.stream().anyMatch(r->!Boolean.TRUE.equals(r.get("ok")))){result.put("status","UNAVAILABLE");result.put("reason","Bounded report budget exceeded (100,000 published profiles or requests, or 100 dimension labels); narrow the request period. No partial population is presented as complete stock.");return result;}
    result.put("snapshot_at",source.getFirst().get("snapshot_at"));
    var safe=new ArrayList<Map<String,Object>>();
    for(var row:source){
      if(row.get("label")==null)continue;
      long stock=((Number)row.get("talent_count")).longValue(),requests=((Number)row.get("requests")).longValue();
      // Suppress the whole cell, including label and ratio, unless both populations meet privacy floors.
      if(stock<5||requests<5||((Number)row.get("clients")).longValue()<5||((Number)row.get("requested_talents")).longValue()<5)continue;
      safe.add(Map.of("dimension",row.get("dimension"),"label",row.get("label"),"current_published_talent",stock,"cohort_requests",requests,"requests_per_current_talent",intensity(requests,stock)));
    }
    result.put("status",safe.isEmpty()?"EMPTY_OR_SUPPRESSED":"AVAILABLE");result.put("rows",safe);
    result.put("privacy","Only dimension cells with at least five current eligible talent, five requests, five distinct requesting clients and five requested talent are returned. Zero/small denominators and cells are omitted together with their label; no total or hidden-cell count allows subtraction. Missing historical dimensions are not assigned to a current profile.");return result;
  }
  static BigDecimal intensity(long requests,long supply){
    if(requests<0||supply<=0)throw new IllegalArgumentException("Nonnegative requests and positive current stock required");
    return BigDecimal.valueOf(requests).divide(BigDecimal.valueOf(supply),4,RoundingMode.HALF_EVEN);
  }
}
