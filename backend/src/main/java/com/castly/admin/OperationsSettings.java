package com.castly.admin;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

@Component
public record OperationsSettings(
    @Value("${castly.admin.operations-enabled:false}") boolean operations,
    @Value("${castly.admin.analytics-enabled:false}") boolean analytics,
    @Value("${castly.admin.exports-enabled:false}") boolean exports) {
  public void require(boolean flag) {
    if (!flag) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
  }
}
