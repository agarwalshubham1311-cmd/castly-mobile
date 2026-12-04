package com.castly;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

/** Real restricted-role HTTP checks: source facts, MFA/RBAC, privacy and appeal independence. */
class LifecycleApiTest extends M734TestSupport {
 @SuppressWarnings("unchecked") Map<String,Object> timing(Map<String,Object> report,String kind,String state){
  return ((List<Map<String,Object>>)((Map<?,?>)report.get("lifecycle_timing")).get("rows")).stream().filter(r->kind.equals(r.get("kind"))&&state.equals(r.get("state"))).findFirst().orElseThrow();
 }
 @SuppressWarnings("unchecked") Map<String,Object> metric(Map<String,Object> row,String key){return (Map<String,Object>)((Map<?,?>)row.get("metrics")).get(key);}
 String reportPath(String day){return "/analytics/trust?from="+day+"&until="+day;}
 @Test void currentRevisionTimingIsAggregatedWithoutPrivateSourcesAndSubjectIdentityDoesNotCarryAdminAuthority() throws Exception {
  var ids=new ArrayList<UUID>();StringBuilder sql=new StringBuilder();
  for(int i=0;i<5;i++){UUID user=UUID.randomUUID(),request=UUID.randomUUID();ids.add(user);ids.add(request);sql.append("insert into auth.users(id) values('").append(user).append("');insert into public.verification_requests(id,user_id,status,statement,consent_version,submitted_at) values('").append(request).append("','").append(user).append("','REJECTED','Secret verification statement must not be returned','verification-v1','2001-02-03');insert into public.verification_decisions(request_id,revision,reviewer_id,decision,reason,created_at) values('").append(request).append("',1,'").append(u(31)).append("','REJECTED','Private actual reviewer reason','2001-02-03 00:01:00+00');");}
  owner(sql.toString());String analyst=login(34);
  var report=object(api("GET",reportPath("2001-02-03"),34,analyst,null).andExpect(status().isOk()));
  var row=timing(report,"verification","REJECTED");assertEquals("AVAILABLE",metric(row,"mean_resolution_seconds").get("status"));assertEquals(0,new BigDecimal("60").compareTo(new BigDecimal(metric(row,"mean_resolution_seconds").get("value").toString())));
  String output=json.writeValueAsString(report.get("lifecycle_timing"));for(UUID id:ids)assertFalse(output.contains(id.toString()));assertFalse(output.contains("Secret verification"));assertFalse(output.contains("Private actual reviewer"));
  api("GET",reportPath("2001-02-03"),33,login(33),null).andExpect(status().isForbidden());
  api("GET",reportPath("2001-02-03"),35,login(35),null).andExpect(status().isForbidden());
  api("GET",reportPath("2001-02-03"),34,analyst,null,"aal1",0).andExpect(status().isForbidden());
  assertEquals(0,data.as(ids.get(0),db->db.sql("select count(*) from lifecycle_private.cells").query(Integer.class).single()).intValue());
  assertEquals(0,data.as(UUID.fromString(u(34)),db->db.sql("select count(*) from lifecycle_private.facts").query(Integer.class).single()).intValue());
  assertThrows(org.springframework.dao.DataAccessException.class,()->data.as(ids.get(0),db->db.sql("select lifecycle_private.appeal_overdue_count(statement_timestamp())").query(Long.class).single()));
 }
 Map<String,Object> enforcePayload(){return Map.of("version",0,"state","TEMPORARILY_SUSPENDED","duration_hours",24,"reason_code","ACCOUNT_COMPROMISE","explanation","Synthetic protective security hold.","evidence_ref","local:lifecycle-test","notes","Private security details","denied",List.of("discovery"));}
 org.springframework.test.web.servlet.ResultActions command(int actor,String session,int target,String operation,Map<String,Object> payload) throws Exception{return api("POST","/users/"+u(target)+"/access",actor,session,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"operation",operation,"payload",payload)));}
 @Test void realAppealReviewRecordsOnlyIndependentActualOutcomesAndNeverReturnsEvidenceOrInventedBacklog() throws Exception {
  String moderator=login(32),operator=login(36),analyst=login(34);var appeals=new ArrayList<String>();
  for(int i=0;i<5;i++){
   int target=180+i;owner("insert into auth.users(id) values('"+u(target)+"') on conflict do nothing;");
   String decision=object(command(32,moderator,target,"ENFORCE",enforcePayload()).andExpect(status().isOk())).get("resource_id").toString();
   var filing=Map.of("request_key",UUID.randomUUID(),"operation","APPEAL_SUBMIT","payload",Map.of("decision_id",decision,"statement","Private appeal evidence requires independent review.","evidence_ref","local:private-lifecycle-evidence"));
   String appeal=object(mvc.perform(post("/api/v1/account/appeals").with(jwt().jwt(j->j.subject(u(target)))).contentType("application/json").content(json.writeValueAsString(filing))).andExpect(status().isOk())).get("resource_id").toString();appeals.add(appeal);
   var review=Map.<String,Object>of("appeal_id",appeal,"appeal_version",1);
   if(i==0)command(32,moderator,target,"APPEAL_REVIEW",review).andExpect(status().isForbidden());
   command(36,operator,target,"APPEAL_REVIEW",review).andExpect(status().isOk());
   command(36,operator,target,"APPEAL_DECIDE",Map.of("appeal_id",appeal,"appeal_version",2,"outcome","UPHELD","resolution","Independent review confirms the protective hold.")).andExpect(status().isOk());
  }
  String today=LocalDate.now(ZoneOffset.UTC).toString();var report=object(api("GET",reportPath(today),34,analyst,null).andExpect(status().isOk()));var row=timing(report,"appeal","UPHELD");
  assertEquals("AVAILABLE",metric(row,"mean_resolution_seconds").get("status"));assertEquals(5,((Number)metric(row,"resolution_samples").get("value")).intValue());
  String ids=String.join("','",appeals),actual=metric(row,"mean_resolution_seconds").get("value").toString();
  owner("do $$declare expected numeric;begin select avg(extract(epoch from(ended_at-submitted_at))) into expected from lifecycle_private.appeal_cycles where appeal_id in('"+ids+"');if expected is null or abs(expected-"+actual+"::numeric)>0.000050001 then raise exception 'Appeal timing does not match actual recorded review endpoints';end if;end$$;");
  String output=json.writeValueAsString(report.get("lifecycle_timing"));for(String id:appeals)assertFalse(output.contains(id));assertFalse(output.contains("Private appeal evidence"));assertFalse(output.contains("local:private-lifecycle-evidence"));
  @SuppressWarnings("unchecked") var overdue=(Map<String,Object>)((Map<?,?>)report.get("lifecycle_timing")).get("overdue_appeals");
  assertNotNull(overdue);assertTrue(json.writeValueAsString(overdue).contains("UNAVAILABLE"),"Today's incomplete UTC snapshot must be unavailable");
  assertEquals(0,data.as(UUID.fromString(u(34)),db->db.sql("select count(*) from lifecycle_private.appeal_cycles").query(Integer.class).single()).intValue());
 }
}
