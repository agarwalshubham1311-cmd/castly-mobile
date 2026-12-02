package com.castly.admin;

import static org.junit.jupiter.api.Assertions.*;
import static com.castly.admin.VerifiedFinancialCalculations.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import org.junit.jupiter.api.Test;

class VerifiedFinancialCalculationsTest {
  static final LocalDate DAY=LocalDate.of(2026,11,30);
  Fact fact(String source,String account,String currency,String sale,String refund,String fee,String settled,String recurring,Period period){
    return new Fact(source,account,currency,DAY.atStartOfDay(ZoneOffset.UTC).toInstant(),Provenance.SYNTHETIC_FIXTURE,
      sale==null?null:new BigDecimal(sale),refund==null?null:new BigDecimal(refund),sale==null?null:BigDecimal.ZERO,fee==null?null:new BigDecimal(fee),settled==null?null:new BigDecimal(settled),recurring==null?null:new BigDecimal(recurring),source,period,DAY,period==Period.YEAR?DAY.plusYears(1):DAY.plusMonths(1),true);
  }
  @Test void syntheticVerifiedFactsKeepCurrenciesSeparateAndUseCorrectFormulas(){
    var facts=List.of(fact("s1","a","INR","1200.00","100.00","30.00","1070.00","1200.00",Period.YEAR),fact("s2","b","INR","200.00","0.00","5.00","195.00","200.00",Period.MONTH),fact("s3","a","USD","100.00","0.00","3.00","97.00","100.00",Period.YEAR));
    var reports=calculate(facts,DAY,Provenance.SYNTHETIC_FIXTURE);assertEquals(2,reports.size());
    var inr=reports.getFirst().metrics();
    assertEquals(new BigDecimal("1400.00"),inr.get("gross_verified_sales").value());
    assertEquals(new BigDecimal("100.00"),inr.get("verified_refunds").value());
    assertEquals(new BigDecimal("1300.00"),inr.get("net_sales").value());
    assertEquals(new BigDecimal("35.00"),inr.get("fees").value());
    assertEquals(new BigDecimal("1265.00"),inr.get("settlement").value());
    assertEquals(new BigDecimal("300.00"),inr.get("mrr").value());assertEquals(new BigDecimal("3600.00"),inr.get("arr").value());assertEquals(new BigDecimal("150.00"),inr.get("arppu").value());
    assertEquals(new BigDecimal("8.33"),reports.getLast().metrics().get("mrr").value());
    assertEquals(new BigDecimal("100.00"),reports.getLast().metrics().get("arr").value(),"ARR must not multiply the rounded display MRR");
  }
  @Test void missingFactsNeverBecomeZeroOrEntitlementRevenue(){
    var report=calculate(List.of(fact("missing","a","INR",null,null,null,null,null,Period.MONTH)),DAY,Provenance.SYNTHETIC_FIXTURE).getFirst();
    assertTrue(report.metrics().values().stream().allMatch(m->m.status().equals("UNAVAILABLE")&&m.value()==null));
    assertEquals(List.of(),calculate(List.of(),DAY,Provenance.VERIFIED_PROVIDER));
    assertTrue(availabilityContract().get("actual_financial_data").startsWith("UNAVAILABLE"));
  }
  @Test void duplicateSourcesMixedProvenanceAndInvalidMoneyFailClosed(){
    var f=fact("one","a","INR","100.00","0.00","0.00","100.00","100.00",Period.MONTH);
    assertThrows(IllegalArgumentException.class,()->calculate(List.of(f,f),DAY,Provenance.SYNTHETIC_FIXTURE));
    assertThrows(IllegalArgumentException.class,()->calculate(List.of(f),DAY,Provenance.VERIFIED_PROVIDER));
    assertThrows(IllegalArgumentException.class,()->fact("bad","a","JPY","1.01","0","0","0","1",Period.MONTH));
    assertThrows(IllegalArgumentException.class,()->fact("bad","a","INR","-1.00","0","0","0","1",Period.MONTH));
    assertThrows(IllegalArgumentException.class,()->fact("bad","a","XXX","1.00","0","0","0","1",Period.MONTH));
    assertThrows(IllegalArgumentException.class,()->calculate(List.of(f),DAY.minusDays(2),Provenance.SYNTHETIC_FIXTURE));
  }
}
