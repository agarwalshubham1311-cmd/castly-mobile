package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.util.ReflectionTestUtils;
class ReportLifecycleContractsTest {
 private ReportTemplates service(LifecycleAnalytics lifecycle){
  var result=new ReportTemplates(new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules(),mock(MarketplaceCohorts.class),mock(EngagementWindows.class),mock(RegistrationRetention.class),new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
  ReflectionTestUtils.setField(result,"lifecycle",lifecycle);return result;
 }
 @Test @SuppressWarnings("unchecked") void timingExportsKeepAbsentDurationsNullAndUseCanonicalSuppression(){
  var life=mock(LifecycleAnalytics.class);when(life.enabled()).thenReturn(true);
  var missing=new LifecycleAnalytics.Metric("UNAVAILABLE",null,"Recorded samples only","No reliable timestamps");
  var counts=new LifecycleAnalytics.Metric("AVAILABLE",7,"Source records","");
  var metrics=new LinkedHashMap<String,Object>();
  for(String name:List.of("first_samples","mean_first_seconds","resolution_samples","mean_resolution_seconds","first_sla_percent","resolution_sla_percent"))metrics.put(name,missing);
  metrics.put("records",counts);
  when(life.report(any(),any(),any(),any())).thenReturn(Map.of("rows",List.of(Map.of("day",LocalDate.now(ZoneOffset.UTC),"kind","verification","state","PENDING","policy_version",0,"coverage","UNKNOWN_HISTORY","metrics",metrics,"source_updated_at",Instant.now()))));
  var db=mock(JdbcClient.class,RETURNS_DEEP_STUBS);var definition=ReportTemplateDefinitions.get("verification-operations");var day=LocalDate.now(ZoneOffset.UTC);
  var report=service(life).render(db,definition,new ReportTemplates.Filters(day,day,"",""));
  var rows=(List<Map<String,Object>>)report.get("rows");assertEquals(1,rows.size());var row=rows.getFirst();
  assertEquals(7,row.get("verification_requests"));assertNull(row.get("mean_resolution_seconds"));assertEquals("UNAVAILABLE",row.get("resolution_timing_status"));assertEquals("PARTIAL",report.get("status"));
  assertEquals(new HashSet<>(definition.columns().stream().map(ReportTemplateDefinitions.Column::key).toList()),row.keySet());
  assertFalse(row.containsKey("source_id"));
 }
 @Test void financialUnavailableRowsNeverAcquireAmountsFromLifecycleCounts(){
  var db=mock(JdbcClient.class,RETURNS_DEEP_STUBS);var day=LocalDate.now(ZoneOffset.UTC);
  var result=service(mock(LifecycleAnalytics.class)).render(db,ReportTemplateDefinitions.get("verified-financial-metrics"),new ReportTemplates.Filters(day,day,"",""));
  assertEquals("UNAVAILABLE",result.get("status"));
  var serialized=new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules().valueToTree(result);
  for(var row:serialized.get("rows")){assertTrue(row.get("amount").isNull());assertTrue(row.get("iso_currency").isNull());assertEquals("UNAVAILABLE",row.get("availability").asText());}
 }
}
