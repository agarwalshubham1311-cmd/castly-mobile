package com.castly.admin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.math.BigDecimal;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;

class SubscriptionLifecycleAnalyticsTest {
 @Test void disabledProjectionDoesNotTouchAnUninstalledSchema(){
  var db=mock(JdbcClient.class);var today=LocalDate.now(ZoneOffset.UTC);
  assertEquals("DISABLED",new SubscriptionLifecycleAnalytics().report(db,new AnalyticsService.Period(today,today)).get("status"));verifyNoInteractions(db);
 }
 @Test void recordsAndDistinctOwnersBothNeedMinimumCell(){
  assertFalse(SubscriptionLifecycleAnalytics.visible(100,4));assertFalse(SubscriptionLifecycleAnalytics.visible(4,100));assertTrue(SubscriptionLifecycleAnalytics.visible(5,5));
 }
 @Test void accessRetentionRequiresCompletedObservationDayAndBothOutcomeCells(){
  var day=LocalDate.of(2020,1,1);
  assertEquals("UNAVAILABLE",SubscriptionLifecycleAnalytics.retentionAvailability(day,day.plusDays(30),10,5));
  assertEquals("AVAILABLE",SubscriptionLifecycleAnalytics.retentionAvailability(day,day.plusDays(31),10,5));
  assertEquals("SUPPRESSED",SubscriptionLifecycleAnalytics.retentionAvailability(day,day.plusDays(31),10,9));
  assertEquals("SUPPRESSED",SubscriptionLifecycleAnalytics.retentionAvailability(day,day.plusDays(31),10,10));
 }
 @Test void ratiosUseTheirOwnCohortAndUnknownPaidFactsNeverBecomeZero(){
  assertEquals(new BigDecimal("33.3333"),SubscriptionLifecycleAnalytics.percent(1,3));assertNull(SubscriptionLifecycleAnalytics.percent(0,0));
  var absent=SubscriptionLifecycleAnalytics.unavailable("Verified paid churn");assertEquals("UNAVAILABLE",absent.status());assertNull(absent.value());assertTrue(absent.reason().contains("not evidence of payment"));
 }
}
