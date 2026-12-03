package com.castly.admin;
import static com.castly.api.ActorDatabase.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Current validity stock; never turns access grants or verification requests into paying people. */
@Service
public class ExecutiveInventory {
 private final boolean enabled;
 public ExecutiveInventory(@Value("${castly.admin.executive-inventory-enabled:false}") boolean enabled){this.enabled=enabled;}
 public boolean enabled(){return enabled;}
 private static final Map<String,String> DEFINITIONS=Map.ofEntries(
  Map.entry("accounts.total","Currently retained registered account records, not lifetime gross registrations or active users"),
  Map.entry("accounts.client","Currently retained accounts whose primary role is client"),Map.entry("accounts.talent","Currently retained accounts whose primary role is talent"),Map.entry("accounts.unselected","Currently retained accounts with no selected primary role"),
  Map.entry("published_talent","Currently published talent profiles; account restrictions can independently hide discovery"),
  Map.entry("effectively_verified_talent","Distinct talent profile IDs with a VERIFIED current request, unexpired request and badge, portfolio review, and matching approved profile digest; publication is separate"),
  Map.entry("active_creator_access","Distinct accounts with at least one currently effective unrevoked creator_pro grant; overlapping source intervals are unioned. Not paying subscribers or permission to perform restricted actions"),
  Map.entry("membership.YEAR_ONE_PROMOTIONAL","Distinct accounts with current explicitly approved founding-year promotional grant intervals; may overlap another classification"),
  Map.entry("membership.LEGACY","Distinct accounts with current explicitly source-labelled legacy grant intervals; payment is unknown"),
  Map.entry("membership.UNKNOWN","Distinct accounts with current unclassified grant intervals; payment is unknown"));
 public Map<String,Object> report(JdbcClient db){
  if(!enabled)return Map.of("status","DISABLED","metrics",List.of());
  db.sql("select set_config('statement_timeout','2000',true)").query().singleRow();
  var observed=rows(db.sql("select metric,private.admin_permission(inventory_private.permission(metric)) as allowed,case when private.admin_permission(inventory_private.permission(metric)) then inventory_private.current_count(metric,statement_timestamp()) end as value,statement_timestamp() as observed_at from unnest(array['accounts.total','accounts.client','accounts.talent','accounts.unselected','published_talent','effectively_verified_talent','active_creator_access','membership.YEAR_ONE_PROMOTIONAL','membership.LEGACY','membership.UNKNOWN']) x(metric)"));
  boolean smallRole=observed.stream().anyMatch(x->x.get("metric").toString().startsWith("accounts.")&&!x.get("metric").equals("accounts.total")&&x.get("value") instanceof Number n&&n.longValue()<5);
  var metrics=new ArrayList<Map<String,Object>>();
  for(var item:observed){String key=item.get("metric").toString();boolean allowed=Boolean.TRUE.equals(item.get("allowed"));long count=allowed?((Number)item.get("value")).longValue():0;boolean suppressed=allowed&&(count<5||(key.equals("accounts.total")&&smallRole));
   var value=new LinkedHashMap<String,Object>();value.put("metric",key);value.put("value",allowed&&!suppressed?count:null);value.put("status",!allowed?"NOT_AUTHORIZED":suppressed?"SUPPRESSED":"AVAILABLE");value.put("definition",DEFINITIONS.get(key));value.put("reason",!allowed?"Source-purpose permission is required":suppressed?"Minimum five; total also suppressed when a small primary-role cell could be recovered by subtraction":"Current source validity observation");metrics.add(value);
  }
  for(String unsupported:List.of("verified_paying_subscribers","complimentary_memberships","trial_memberships"))metrics.add(Map.of("metric",unsupported,"status","UNAVAILABLE","definition","Unique accounts under a separately verified source classification","reason","Required verified paid/trial/complimentary source adapters are absent; active access never proves payment"));
  return Map.of("definition_version","executive.inventory.v1","status","AVAILABLE_WITH_SOURCE_LIMITATIONS","observed_at",observed.getFirst().get("observed_at"),"metrics",metrics,"scope","Current inventory independent of selected creation period. Distinct accounts/profiles, not proof of unique humans. Financial-purpose stock requires finance.read. Unsupported classifications remain unavailable, not zero.","precision","UTC-second source validity boundaries; counters may observe start/expiry up to one second late. Authorization and entitlement enforcement retain full timestamp precision.","provenance","Source-only 16-shard indexed time-prefix projection. Overlapping per-account grant validity intervals are unioned, including future intervals and gaps. No interactive population scans or historical stock reconstruction.");
 }
}
