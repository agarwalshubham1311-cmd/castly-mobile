package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
class RegistrationRetentionTest {
 final LocalDate reg=LocalDate.of(2026,1,1),installed=reg.minusDays(1);
 @Test void maturityRequiresAnEntireObservationDayAndOneCoherentDenominator(){
  assertEquals("UNAVAILABLE",RegistrationRetention.retention(reg,7,reg.plusDays(7),installed,12,6).status());
  assertEquals(new BigDecimal("50.0000"),RegistrationRetention.retention(reg,7,reg.plusDays(8),installed,12,6).value());
  assertEquals("UNAVAILABLE",RegistrationRetention.retention(reg,30,reg.plusDays(10),installed,12,6).status());
 }
 @Test void suppressionAndSourceCoverageCannotBeBypassed(){
  assertNull(RegistrationRetention.retention(reg,1,reg.plusDays(2),installed,12,4).value());
  assertNull(RegistrationRetention.retention(reg,1,reg.plusDays(2),installed,6,5).value());
  assertNull(RegistrationRetention.retention(reg,1,reg.plusDays(2),reg.plusDays(1),12,6).value());
  assertNull(RegistrationRetention.retention(reg,1,reg.plusDays(100),installed,12,6).value());
  assertNull(RegistrationRetention.retention(reg,1,reg.plusDays(2),installed,0,0).value());
 }
}
