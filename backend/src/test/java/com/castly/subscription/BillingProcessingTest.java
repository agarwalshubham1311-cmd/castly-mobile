package com.castly.subscription;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
class BillingProcessingTest {
 @Test void errorsAreFixedCodesWithoutExceptionMessages(){
  assertArrayEquals(new String[]{"RETRYABLE_FAILURE","PROVIDER_UNAVAILABLE"},BillingProcessing.failure(new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Must never persist provider body")));
  assertArrayEquals(new String[]{"TERMINAL_FAILURE","SOURCE_INVALID"},BillingProcessing.failure(new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY,"Must never persist purchase token")));
  assertArrayEquals(new String[]{"TERMINAL_FAILURE","AUTHORIZATION_DENIED"},BillingProcessing.failure(new ResponseStatusException(HttpStatus.FORBIDDEN)));
  assertArrayEquals(new String[]{"TERMINAL_FAILURE","SOURCE_CONFLICT"},BillingProcessing.failure(new ResponseStatusException(HttpStatus.CONFLICT)));
 }
 @Test void unknownDatabaseCommitOutcomeNeverClaimsAConfirmedFailure(){
  assertArrayEquals(new String[]{"UNCERTAIN","DATABASE_OUTCOME_UNKNOWN"},BillingProcessing.failure(new org.springframework.dao.DataAccessResourceFailureException("Sensitive connection data")));
  assertArrayEquals(new String[]{"UNCERTAIN","INTERNAL_OUTCOME_UNKNOWN"},BillingProcessing.failure(new IllegalStateException("Unknown provider state")));
 }
}
