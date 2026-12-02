package com.castly.support;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.server.ResponseStatusException;

class SupportConfigurationTest {
  @Test void defaultsCannotStartARetentionPoolOrExposeSupport() {
    new ApplicationContextRunner().withUserConfiguration(RetentionConfiguration.class).run(context->{
      assertNull(context.getStartupFailure());assertFalse(context.containsBean("retentionWorker"));assertFalse(context.containsBean("retentionTick"));
    });
    var disabled=new SupportSettings(false,false);assertEquals(404,assertThrows(ResponseStatusException.class,disabled::require).getStatusCode().value());
  }
  @Test void activationRequiresExplicitPolicyReviewBeforeConnectingAnywhere() {
    new ApplicationContextRunner().withUserConfiguration(RetentionConfiguration.class)
      .withPropertyValues("castly.support.retention-worker-enabled=true","castly.support.retention-policy-approved=false")
      .run(context->{
        assertNotNull(context.getStartupFailure());Throwable cause=context.getStartupFailure();while(cause.getCause()!=null)cause=cause.getCause();
        assertInstanceOf(IllegalStateException.class,cause);assertEquals("Retention policy review is required before enabling cleanup",cause.getMessage());
      });
  }
  @Test void policyApprovalNeverAuthorizesAnAdministratorDatabaseLogin() {
    new ApplicationContextRunner().withUserConfiguration(RetentionConfiguration.class)
      .withPropertyValues("castly.support.retention-worker-enabled=true","castly.support.retention-policy-approved=true","castly.support.retention-user=postgres","castly.support.retention-password=synthetic-only")
      .run(context->{assertNotNull(context.getStartupFailure());Throwable cause=context.getStartupFailure();while(cause.getCause()!=null)cause=cause.getCause();assertEquals("Dedicated retention credentials required",cause.getMessage());});
  }
}
