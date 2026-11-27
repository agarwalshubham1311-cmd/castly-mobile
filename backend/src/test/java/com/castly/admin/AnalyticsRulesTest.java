package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import java.time.*;
import org.junit.jupiter.api.Test;
class AnalyticsRulesTest {
 @Test void formulaInjectionAndQuotingAreNeutralized(){for(String value:new String[]{"=cmd()","=cmd()\nline","+SUM(A1)","-1+2","@cmd","  =HYPERLINK()","\tcmd","\rcmd"})assertTrue(AnalyticsService.csvCell(value).startsWith("\"'"));assertEquals("\"a\"\"b,c\"",AnalyticsService.csvCell("a\"b,c"));assertEquals("\"\"",AnalyticsService.csvCell(null));}
 @Test void periodBoundsLeapYearsAndPreviousPeriodAreExplicit(){var p=new AnalyticsService.Period(LocalDate.of(2024,1,1),LocalDate.of(2024,12,31));assertEquals(LocalDate.of(2022,12,31),p.previous().from());assertEquals(LocalDate.of(2023,12,31),p.previous().until());assertThrows(Exception.class,()->new AnalyticsService.Period(LocalDate.of(2024,1,1),LocalDate.of(2025,1,1)));assertThrows(Exception.class,()->new AnalyticsService.Period(LocalDate.now(ZoneOffset.UTC),LocalDate.now(ZoneOffset.UTC).plusDays(1)));assertThrows(Exception.class,()->new AnalyticsService.Period(LocalDate.of(2024,2,1),LocalDate.of(2024,1,1)));}
 @Test void modulesFailClosedByDefaultAndUnknownContractsAreRejected(){var settings=new OperationsSettings(false,false,false);assertThrows(Exception.class,()->settings.require(settings.operations()));assertThrows(Exception.class,()->settings.require(settings.analytics()));assertThrows(Exception.class,()->settings.require(settings.exports()));assertThrows(Exception.class,()->OperationsService.permission("messages"));assertThrows(Exception.class,()->AnalyticsService.permission("tokens"));}
 @Test void calendarGroupingPreservesSuppressionAndNeverSumsDailyActors(){
 var rows=new java.util.ArrayList<java.util.Map<String,Object>>();
 rows.add(new java.util.HashMap<>(java.util.Map.of("day","2026-11-23","kind","account","status","client","value",5,"suppressed",false)));
 rows.add(new java.util.HashMap<>(java.util.Map.of("day","2026-11-24","kind","account","status","client","value",7,"suppressed",false)));
 assertEquals(new java.math.BigDecimal("12"),AnalyticsService.group(rows,false).getFirst().get("value"));
 rows.add(new java.util.HashMap<>(java.util.Map.of("day","2026-11-25","kind","account","status","client","suppressed",true)));
 rows.add(new java.util.HashMap<>(java.util.Map.of("day","2026-11-25","kind","engagement","status","qualifying_daily_actors","value",100,"suppressed",false)));
 var grouped=AnalyticsService.group(rows,true);assertEquals(1,grouped.size());assertNull(grouped.getFirst().get("value"));assertEquals(true,grouped.getFirst().get("suppressed"));
 }
}
