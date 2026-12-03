package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
class InvestigationSourceGatesTest {
 @Test void disabledSourceModuleStopsBeforeAuthenticationOrSourceQueries(){
  var admin=mock(AdminService.class);var sources=mock(InvestigationSources.class);
  var controller=new InvestigationSourcesController(admin,new OperationsSettings(true,false,false),sources,false,true,true,true);
  var error=assertThrows(ResponseStatusException.class,()->controller.list(null,UUID.randomUUID(),"access-denials","",25,null));
  assertEquals(404,error.getStatusCode().value());verifyNoInteractions(admin,sources);
 }
 @Test void originalVerificationBillingAndEnforcementFlagsRemainRequired(){
  var admin=mock(AdminService.class);var sources=mock(InvestigationSources.class);
  var controller=new InvestigationSourcesController(admin,new OperationsSettings(true,false,false),sources,true,false,false,false);
  for(String kind:new String[]{"verification-inconsistencies","billing-anomalies","account-compromise","restriction-history"}) {
   var error=assertThrows(ResponseStatusException.class,()->controller.list(null,UUID.randomUUID(),kind,"",25,null));assertEquals(404,error.getStatusCode().value());
  }
  verifyNoInteractions(admin,sources);
 }
}
