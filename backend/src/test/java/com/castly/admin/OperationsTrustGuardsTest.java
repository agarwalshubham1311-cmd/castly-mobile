package com.castly.admin;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.castly.trust.*;
import java.util.UUID;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.server.ResponseStatusException;

/** Tests feature gates after admin authorization and before any private database access. */
class OperationsTrustGuardsTest {
  private OperationsTrustController controller() {
    AdminService authorized=mock(AdminService.class,invocation->{
      if(invocation.getMethod().getName().equals("authorized")) {
        Function<JdbcClient,?> operation=invocation.getArgument(6);
        // Null DB deliberately detects any query attempted before the inherited feature gate.
        return operation.apply(null);
      }
      return org.mockito.Answers.RETURNS_DEFAULTS.answer(invocation);
    });
    return new OperationsTrustController(authorized,new OperationsSettings(true,true,true),
      new DisputeService(null,null,false),null,new SafetyService(null,null,null,null,false));
  }
  @Test void disputeReadDecisionAndPreviewRetainTheExistingDisabledGuard() {
    var c=controller();var id=UUID.randomUUID();
    assertEquals(503,assertThrows(ResponseStatusException.class,()->c.dispute(null,id,id,null)).getStatusCode().value());
    assertEquals(503,assertThrows(ResponseStatusException.class,()->c.decideDispute(null,id,id,new OperationsTrustController.DisputeDecision("OPEN","UNDER_REVIEW","Synthetic review"),null)).getStatusCode().value());
    assertEquals(503,assertThrows(ResponseStatusException.class,()->c.preview(null,id,id,id,null)).getStatusCode().value());
  }
  @Test void reportReadCannotBypassTheOriginalReportingFeatureGuard() {
    var c=controller();var id=UUID.randomUUID();
    assertEquals(503,assertThrows(ResponseStatusException.class,()->c.report(null,id,id,null)).getStatusCode().value());
  }
}
