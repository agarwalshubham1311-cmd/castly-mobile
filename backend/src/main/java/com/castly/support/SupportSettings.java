package com.castly.support;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Component
public record SupportSettings(
    @Value("${castly.support.enabled:false}") boolean enabled,
    @Value("${castly.support.retention-worker-enabled:false}") boolean retentionWorkerEnabled) {
  public void require() {
    if (!enabled) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Support cases are not enabled");
  }
}
