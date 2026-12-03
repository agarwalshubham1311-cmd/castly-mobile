package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
class ExecutiveInventoryTest {
 @Test void disabledInventoryDoesNotReadUninstalledSchema(){var db=mock(JdbcClient.class);assertEquals("DISABLED",new ExecutiveInventory(false).report(db).get("status"));verifyNoInteractions(db);}

 @Test void disabledExecutiveCompositionPreservesTheExistingAnalyticsContract(){
  var db=mock(JdbcClient.class,org.mockito.Mockito.RETURNS_DEEP_STUBS);var service=new AnalyticsService();var retention=mock(RegistrationRetention.class);
  org.springframework.test.util.ReflectionTestUtils.setField(service,"executive",new ExecutiveInventory(false));
  org.springframework.test.util.ReflectionTestUtils.setField(service,"retention",retention);
  org.springframework.test.util.ReflectionTestUtils.setField(service,"mapper",new com.fasterxml.jackson.databind.ObjectMapper().findAndRegisterModules());
  var today=java.time.LocalDate.now(java.time.ZoneOffset.UTC);var result=service.report(db,"executive",new AnalyticsService.Period(today,today));
  assertFalse(result.containsKey("executive_inventory"));assertFalse(result.containsKey("registration_retention"));verifyNoInteractions(retention);
  verify(db,never()).sql(contains("inventory_private"));
 }
}
