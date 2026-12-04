package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import com.castly.recovery.RecoveryStatus;
import com.castly.retention.RetentionArchiveStatus;
class MaintenanceStatusGatesTest {
 @Test void disabledOperationsStopsBeforeDatabaseOrAuthorization(){
  var admin=mock(AdminService.class);var recovery=mock(RecoveryStatus.class);var archive=mock(RetentionArchiveStatus.class);
  var controller=new MaintenanceStatusController(admin,new OperationsSettings(false,false,false),recovery,archive);
  assertEquals(404,assertThrows(ResponseStatusException.class,()->controller.recovery(null,UUID.randomUUID(),null)).getStatusCode().value());
  assertEquals(404,assertThrows(ResponseStatusException.class,()->controller.archive(null,UUID.randomUUID(),null)).getStatusCode().value());verifyNoInteractions(admin,recovery,archive);
 }
}
