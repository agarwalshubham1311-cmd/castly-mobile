package com.castly;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import com.castly.api.ActorDatabase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.*;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.*;

/** Shared disposable-only fixture for the final Phase7 modules. Never connects to hosted services. */
@SpringBootTest(properties={
 "spring.datasource.url=jdbc:postgresql://127.0.0.1:55432/castly_spring_test",
 "spring.datasource.username=castly_api","spring.datasource.password=castly-api-local-test",
 "castly.jwt.issuer=http://127.0.0.1:59999/auth/v1","castly.jwt.mode=jwks","castly.jwt.public-key=sb_publishable_local_fixture",
 "castly.admin.enabled=true","castly.admin.users-enabled=true","castly.admin.operations-enabled=true",
 "castly.admin.analytics-enabled=true","castly.admin.exports-enabled=true","castly.admin.enforcement-enabled=true",
 "castly.admin.report-templates-enabled=true","castly.admin.executive-inventory-enabled=true",
 "castly.admin.lifecycle-analytics-enabled=true","castly.admin.subscription-analytics-enabled=true",
 "castly.admin.investigation-sources-enabled=true","castly.billing.operations-enabled=true",
 "castly.support.enabled=true","castly.support.retention-worker-enabled=false","castly.support.retention-policy-approved=false",
 "castly.subscriptions.enabled=true","castly.trust.verification-enabled=true","castly.trust.reporting-enabled=true",
 "castly.trust.disputes-enabled=true","castly.trust.reviews-enabled=true","castly.trust.signals-enabled=true",
 "castly.phase6.analytics-enabled=true","castly.phase6.analytics-key=fixture-phase6-analytics-key-at-least-32-characters",
 "castly.admin.audit-key=local-only-audit-key-at-least-32-characters","castly.cors-origins=http://localhost:8081"
})
@AutoConfigureMockMvc
@DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
abstract class M734TestSupport {
 @DynamicPropertySource static void prepare(DynamicPropertyRegistry ignored) throws Exception {
  if(com.castly.testutil.TestProcesses.run(new ProcessBuilder("node","scripts/prepare-test-db.cjs"))!=0)throw new IllegalStateException("Disposable fixture preparation failed");
 }
 @Autowired protected MockMvc mvc;
 @Autowired protected ObjectMapper json;
 @Autowired protected ActorDatabase data;
 protected static final String AUTH_SESSION="10000000-0000-0000-0000-000000000001";
 protected static String u(int n){return "00000000-0000-0000-0000-"+String.format("%012d",n);}
 protected void owner(String sql) throws Exception {
  var p=new ProcessBuilder("docker","exec","-i","castly-spring-test-db","psql","-U","postgres","-d","castly_spring_test","-v","ON_ERROR_STOP=1").redirectErrorStream(true).start();
  p.getOutputStream().write(sql.getBytes(StandardCharsets.UTF_8));p.getOutputStream().close();String output=new String(p.getInputStream().readAllBytes(),StandardCharsets.UTF_8);if(p.waitFor()!=0)throw new IllegalStateException(output);
 }
 @BeforeEach void resetAdministrativeFixture() throws Exception {owner(Files.readString(Path.of("scripts/admin-test-fixtures.sql")));}
 protected ResultActions api(String method,String path,int user,String session,String body) throws Exception {return api(method,path,user,session,body,"aal2",0);}
 protected ResultActions api(String method,String path,int user,String session,String body,String aal,long age) throws Exception {
  var r=request(org.springframework.http.HttpMethod.valueOf(method),"/api/v1/admin"+path);
  if(user>0)r.with(jwt().jwt(j->j.subject(u(user)).claim("role","authenticated").claim("aal",aal).claim("session_id",AUTH_SESSION).claim("amr",List.of(Map.of("method","totp","timestamp",Instant.now().minusSeconds(age).getEpochSecond())))));
  if(session!=null)r.header("X-Castly-Admin-Session",session);if(body!=null)r.contentType("application/json").content(body);return mvc.perform(r);
 }
 protected Map<String,Object> object(ResultActions result) throws Exception {return json.readValue(result.andReturn().getResponse().getContentAsString(),new com.fasterxml.jackson.core.type.TypeReference<>(){});}
 protected String login(int actor) throws Exception {return ((Map<?,?>)object(api("POST","/sessions",actor,null,null).andExpect(status().isOk())).get("session")).get("id").toString();}
}
