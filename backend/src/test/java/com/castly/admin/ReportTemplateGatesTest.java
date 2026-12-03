package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
class ReportTemplateGatesTest {
 @Test void reportModuleDefaultsStopBeforeAuthorizationOrDatabaseWork(){
  var admin=mock(AdminService.class);var reports=mock(ReportTemplates.class);var controller=new ReportTemplatesController(admin,reports,new OperationsSettings(true,true,true),false);
  assertEquals(404,assertThrows(ResponseStatusException.class,()->controller.catalog(null,UUID.randomUUID(),null)).getStatusCode().value());verifyNoInteractions(admin,reports);
 }
 @Test void twelveDefinitionsHaveDistinctReviewedSchemasAndUnsupportedSourcesCannotBeSelected(){
  var definitions=ReportTemplateDefinitions.all();assertEquals(12,definitions.size());assertEquals(12,definitions.stream().map(ReportTemplateDefinitions.Definition::id).distinct().count());
  for(var definition:definitions){assertFalse(definition.provenance().isBlank());assertFalse(definition.timeSemantics().isBlank());assertEquals(definition.columns().size(),definition.columns().stream().map(ReportTemplateDefinitions.Column::key).distinct().count());assertFalse(definition.limitations().isEmpty());}
  assertThrows(ResponseStatusException.class,()->ReportTemplateDefinitions.get("private-messages"));
 }
}
