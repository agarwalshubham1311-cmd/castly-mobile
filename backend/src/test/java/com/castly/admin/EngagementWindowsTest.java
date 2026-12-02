package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
class EngagementWindowsTest {
 @Test void returningProtectsBothCellsAndFrequencyUsesDistinctActors(){
  assertEquals("SUPPRESSED",EngagementWindows.returning(5,6,"Returning",true).status());
  assertEquals("AVAILABLE",EngagementWindows.returning(5,10,"Returning",true).status());
  assertEquals(new BigDecimal("1.5000"),EngagementWindows.frequency(18,12,"Mean days",true).value());
  assertNull(EngagementWindows.frequency(0,0,"No subjects",true).value());
 }
 @Test void unprovenHistoryIsPartialAndNeverPresentedAsComplete(){
  assertEquals("PARTIAL",EngagementWindows.count(12,"Retained facts",false).status());
  assertEquals("AVAILABLE",EngagementWindows.count(12,"Full window",true).status());
  assertNull(EngagementWindows.count(4,"Small cell",true).value());
 }
}
