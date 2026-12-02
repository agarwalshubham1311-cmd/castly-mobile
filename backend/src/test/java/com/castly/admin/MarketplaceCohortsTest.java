package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
class MarketplaceCohortsTest {
  @Test void ratesUseOneRequestCohortAndPreserveUnknownHistory(){
    assertEquals(new BigDecimal("40.0000"),MarketplaceCohorts.rate(12,30,"Same cohort",false).value());
    assertNull(MarketplaceCohorts.rate(12,30,"Same cohort",true).value());
    assertEquals("UNAVAILABLE",MarketplaceCohorts.rate(12,30,"Same cohort",true).status());
    assertEquals("UNAVAILABLE",MarketplaceCohorts.rate(0,0,"No denominator",false).status());
  }
  @Test void numeratorAndComplementBothRequireMinimumCells(){
    assertEquals("SUPPRESSED",MarketplaceCohorts.rate(4,30,"Small numerator",false).status());
    assertEquals("SUPPRESSED",MarketplaceCohorts.rate(26,30,"Small complement",false).status());
    assertEquals("AVAILABLE",MarketplaceCohorts.rate(5,10,"Sufficient cells",false).status());
    assertEquals("SUPPRESSED",MarketplaceCohorts.count(0,"Known source zero, hidden for privacy").status());
  }
}
