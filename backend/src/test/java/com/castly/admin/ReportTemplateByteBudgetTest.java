package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.server.ResponseStatusException;
class ReportTemplateByteBudgetTest {
 @Test void localizedDefinitionGrowthCannotProduceAnOversizeExportOrSuccessfulAudit(){
  var db=mock(JdbcClient.class,RETURNS_DEEP_STUBS);var windows=mock(EngagementWindows.class);var retention=mock(RegistrationRetention.class);
  var points=new ArrayList<Map<String,Object>>();String description="Qualifying aggregate observation · данные ".repeat(50);
  for(int day=0;day<60;day++){
   var metrics=new LinkedHashMap<String,Object>();
   for(String name:List.of("dau","wau","mau","weekly_returning","monthly_returning","weekly_frequency","monthly_frequency"))metrics.put(name,Map.of("status","PARTIAL","value",5,"definition",description,"reason","Synthetic localized source coverage fixture"));
   points.add(Map.of("day",LocalDate.now(ZoneOffset.UTC).minusDays(day).toString(),"metrics",metrics));
  }
  when(windows.report(eq(db),any())).thenReturn(Map.of("series",points));when(retention.report(eq(db),any())).thenReturn(Map.of("series",List.of(),"reason","No eligible prospective registration cohort"));
  var reports=new ReportTemplates(new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules(),mock(MarketplaceCohorts.class),windows,retention,new io.micrometer.core.instrument.simple.SimpleMeterRegistry());
  var filters=new ReportTemplates.Filters(LocalDate.now(ZoneOffset.UTC).minusDays(59),LocalDate.now(ZoneOffset.UTC),"","");
  var error=assertThrows(ResponseStatusException.class,()->reports.export(db,ReportTemplateDefinitions.get("engagement-retention"),filters));
  assertEquals(422,error.getStatusCode().value());verify(db,never()).sql(startsWith("insert into admin_private.report_exports"));
 }
}
