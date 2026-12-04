package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
class LifecycleAnalyticsTest {
 @Test void meanUsesTotalSecondsAndSampleCountRatherThanAveragingShardMeans(){
  var actual=LifecycleAnalytics.mean(10,10,new BigDecimal("100"),0,"Recorded seconds");assertEquals("AVAILABLE",actual.status());assertEquals(new BigDecimal("10.0000"),actual.value());
  assertEquals(new BigDecimal("3.3333"),LifecycleAnalytics.mean(6,6,new BigDecimal("20"),0,"Recorded seconds").value());
 }
 @Test void missingOrOpenCompletionIsUnavailableRatherThanZeroAndSmallComplementCannotBeRecovered(){
  assertEquals("UNAVAILABLE",LifecycleAnalytics.mean(0,10,BigDecimal.ZERO,10,"Historical seconds").status());assertNull(LifecycleAnalytics.mean(0,10,BigDecimal.ZERO,0,"Open seconds").value());
  assertEquals("SUPPRESSED",LifecycleAnalytics.mean(5,6,BigDecimal.TEN,1,"Sampled seconds").status());
  assertEquals("PARTIAL",LifecycleAnalytics.mean(5,10,BigDecimal.TEN,5,"Known samples only").status());
 }
 @Test void slaUsesTheSameAssessedOutcomeDenominatorAndProtectsBothOutcomeCells(){
  assertEquals(new BigDecimal("50.0000"),LifecycleAnalytics.compliance(5,10,"Recorded target").value());
  assertEquals("SUPPRESSED",LifecycleAnalytics.compliance(9,10,"Recorded target").status());assertEquals("SUPPRESSED",LifecycleAnalytics.compliance(10,10,"Recorded target").status());assertNull(LifecycleAnalytics.compliance(0,0,"No outcomes").value());
 }
 @Test void disabledProjectionStopsBeforeReadingAnUninstalledSchema(){var db=mock(JdbcClient.class);var today=LocalDate.now(ZoneOffset.UTC);assertEquals("DISABLED",new LifecycleAnalytics(false).report(db,new AnalyticsService.Period(today,today),List.of("support"),"").get("status"));verifyNoInteractions(db);}
 @Test void overdueSnapshotsRequireActualProspectiveCoverageAndCompletedUtcDays(){
  Instant start=Instant.parse("2026-12-04T10:00:00Z"),now=Instant.parse("2026-12-06T09:00:00Z");
  assertFalse(LifecycleAnalytics.observableDay(LocalDate.parse("2026-12-03"),start,now));
  assertTrue(LifecycleAnalytics.observableDay(LocalDate.parse("2026-12-04"),start,now));
  assertTrue(LifecycleAnalytics.observableDay(LocalDate.parse("2026-12-05"),start,now));
  assertFalse(LifecycleAnalytics.observableDay(LocalDate.parse("2026-12-06"),start,now));
  assertFalse(LifecycleAnalytics.observableDay(LocalDate.parse("2026-12-04"),Instant.parse("2026-12-04T23:59:59.500Z"),now));
 }

 @Test void unreviewedKindsAndUnboundedStatesAreRejectedBeforeAnySql(){
  var db=mock(JdbcClient.class);var today=LocalDate.now(ZoneOffset.UTC);var period=new AnalyticsService.Period(today,today);var service=new LifecycleAnalytics(true);
  assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.report(db,period,List.of("billing"),""));
  assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.report(db,period,List.of(),""));
  assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.report(db,period,List.of("support"),"x".repeat(41)));
  verifyNoInteractions(db);
 }
 @Test void invalidProjectedDurationDoesNotBecomeAnAvailableMetric(){
  assertEquals("UNAVAILABLE",LifecycleAnalytics.mean(5,5,new BigDecimal("-1"),0,"Actual source seconds").status());
  assertEquals("UNAVAILABLE",LifecycleAnalytics.mean(10,5,BigDecimal.TEN,0,"Actual source seconds").status());
 }

}
