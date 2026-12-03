package com.castly.admin;
import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
class InvestigationSourceTimelineTest {
 private Map<String,Object> event(String kind,String ref,String at){var value=new LinkedHashMap<String,Object>();value.put("source_kind",kind);value.put("reference",ref);value.put("recorded_at",at);return value;}
 @Test void sameRecordedDecisionIsDeduplicatedAcrossAdaptersWithoutCollapsingDifferentSources(){
  var groups=List.of(Map.<String,Object>of("items",List.of(event("account-compromise","decision-1","2026-12-01T12:00:00Z"))),Map.<String,Object>of("items",List.of(event("restriction-history","decision-1","2026-12-01T12:00:00Z"))),Map.<String,Object>of("items",List.of(event("billing-anomalies","decision-1","2026-12-01T12:01:00Z"))));
  var timeline=InvestigationSources.timeline(groups);assertEquals(2,timeline.size());assertEquals("billing-anomalies",timeline.getFirst().get("source_kind"));assertEquals(List.of("account-compromise","restriction-history"),timeline.getLast().get("source_aliases"));
 }
 @Test void unknownOccurrenceTimeIsNotInventedAndRemainsAfterRecordedEvents(){
  var timeline=InvestigationSources.timeline(List.of(Map.of("items",List.of(event("verification-inconsistencies","profile-1",null),event("access-denials","1","2026-12-01T00:00:00Z")))));
  assertEquals("access-denials",timeline.getFirst().get("source_kind"));assertNull(timeline.getLast().get("recorded_at"));
 }
}
