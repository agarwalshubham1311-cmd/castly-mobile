package com.castly;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.castly.admin.*;
import com.castly.api.ActorDatabase;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.*;

@SpringBootTest(
    properties = {
      "spring.datasource.url=jdbc:postgresql://127.0.0.1:55432/castly_spring_test",
      "spring.datasource.username=castly_api",
      "spring.datasource.password=castly-api-local-test",
      "castly.jwt.issuer=http://127.0.0.1:59999/auth/v1",
      "castly.jwt.mode=jwks",
      "castly.admin.enabled=true",
      "castly.admin.users-enabled=true",
      "castly.admin.operations-enabled=true",
      "castly.admin.investigation-sources-enabled=true",
      "castly.admin.report-templates-enabled=true",
      "castly.admin.executive-inventory-enabled=true",
      "castly.admin.lifecycle-analytics-enabled=true",
      "castly.billing.operations-enabled=true",
      "castly.support.enabled=true",
      "castly.admin.analytics-enabled=true",
      "castly.admin.exports-enabled=true",
      "castly.admin.enforcement-enabled=true",
      "castly.subscriptions.enabled=true",
      "castly.trust.verification-enabled=true",
      "castly.trust.reporting-enabled=true",
      "castly.trust.disputes-enabled=true",
      "castly.trust.reviews-enabled=true",
      "castly.trust.signals-enabled=true",
      "castly.phase6.analytics-enabled=true",
      "castly.phase6.analytics-key=fixture-phase6-analytics-key-at-least-32-characters",
      "castly.admin.audit-key=local-only-audit-key-at-least-32-characters",
      "castly.cors-origins=http://localhost:8081"
    })
@AutoConfigureMockMvc
@org.springframework.test.annotation.DirtiesContext(
    classMode = org.springframework.test.annotation.DirtiesContext.ClassMode.AFTER_CLASS)
class AdminApiTest {
  static com.sun.net.httpserver.HttpServer storageFixture;
  static final java.util.concurrent.atomic.AtomicReference<
          java.util.function.Function<com.sun.net.httpserver.HttpExchange, String>>
      storageReply = new java.util.concurrent.atomic.AtomicReference<>();

  @AfterAll
  static void stopStorageFixture() {
    if (storageFixture != null) storageFixture.stop(0);
  }

  @DynamicPropertySource
  static void prepare(DynamicPropertyRegistry registry) throws Exception {
    storageFixture =
        com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
    storageFixture.createContext(
        "/storage/v1/object/sign/portfolio/",
        exchange -> {
          try {
            String reply = storageReply.get() == null ? "{}" : storageReply.get().apply(exchange);
            byte[] bytes = reply.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
          } finally {
            exchange.close();
          }
        });
    storageFixture.start();
    registry.add(
        "castly.jwt.issuer",
        () -> "http://127.0.0.1:" + storageFixture.getAddress().getPort() + "/auth/v1");
    registry.add("castly.jwt.public-key", () -> "sb_publishable_local_fixture");
    if (com.castly.testutil.TestProcesses.run(new ProcessBuilder("node", "scripts/prepare-test-db.cjs"))
        != 0) throw new IllegalStateException("Disposable DB preparation failed");
  }

  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired ActorDatabase data;
  @Autowired AdminService service;

  static String u(int n) {
    return "00000000-0000-0000-0000-" + String.format("%012d", n);
  }

  static final String AUTH_SESSION = "10000000-0000-0000-0000-000000000001";

  void owner(String sql) throws Exception {
    var p =
        new ProcessBuilder(
                "docker",
                "exec",
                "-i",
                "castly-spring-test-db",
                "psql",
                "-U",
                "postgres",
                "-d",
                "castly_spring_test",
                "-v",
                "ON_ERROR_STOP=1")
            .redirectErrorStream(true)
            .start();
    p.getOutputStream().write(sql.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    p.getOutputStream().close();
    String result = new String(p.getInputStream().readAllBytes());
    if (p.waitFor() != 0) throw new IllegalStateException(result);
  }

  @BeforeEach
  void fixture() throws Exception {
    owner(
        "truncate"
            + " operations_private.enforcement_points,operations_private.enforcement_cells,enforcement_private.accounts,enforcement_private.capabilities,enforcement_private.decisions,enforcement_private.notes,enforcement_private.proposals,enforcement_private.appeals,enforcement_private.commands,enforcement_private.events,enforcement_private.notices"
            + " restart identity cascade;");
    owner("update marketplace_private.supply_facts set hidden_until='-infinity';");
    owner(Files.readString(Path.of("scripts/admin-test-fixtures.sql")));
  }

  ResultActions call(
      String method, String path, int user, String session, String body, String aal, long age)
      throws Exception {
    var r = request(org.springframework.http.HttpMethod.valueOf(method), "/api/v1/admin" + path);
    if (user > 0)
      r.with(
          jwt()
              .jwt(
                  j ->
                      j.subject(u(user))
                          .claim("role", "authenticated")
                          .claim("aal", aal)
                          .claim("session_id", AUTH_SESSION)
                          .claim(
                              "amr",
                              List.of(
                                  Map.of(
                                      "method",
                                      "totp",
                                      "timestamp",
                                      Instant.now().minusSeconds(age).getEpochSecond())))));
    if (session != null) r.header("X-Castly-Admin-Session", session);
    if (body != null) r.contentType("application/json").content(body);
    return mvc.perform(r);
  }

  ResultActions call(String method, String path, int user, String session, String body)
      throws Exception {
    return call(method, path, user, session, body, "aal2", 0);
  }

  Map<String, Object> object(ResultActions result) throws Exception {
    return json.readValue(
        result.andReturn().getResponse().getContentAsString(),
        new com.fasterxml.jackson.core.type.TypeReference<>() {});
  }

  String login(int user) throws Exception {
    var result = object(call("POST", "/sessions", user, null, null).andExpect(status().isOk()));
    return ((Map<?, ?>) result.get("session")).get("id").toString();
  }

  String change(String roles, String state, long version) {
    return "{\"roles\":[\""
        + roles
        + "\"],\"state\":\""
        + state
        + "\",\"expected_version\":"
        + version
        + ",\"reason\":\"Reviewed access change\"}";
  }

  String invite(String s, int target) throws Exception {
    return object(
            call(
                    "POST",
                    "/invitations",
                    31,
                    s,
                    "{\"user_id\":\""
                        + u(target)
                        + "\",\"roles\":[\"ANALYST\"],\"reason\":\"Approved analyst access\"}")
                .andExpect(status().isOk()))
        .get("token")
        .toString();
  }

  @Test
  void m72DirectoryIsBoundedEscapedAndPermissionScoped() throws Exception {
    String support = login(33);
    var first = object(call("GET", "/users?limit=7", 33, support, null).andExpect(status().isOk()));
    assertEquals(7, ((List<?>) first.get("items")).size());
    String after = first.get("next_after").toString();
    var second =
        object(
            call("GET", "/users?limit=7&after=" + after, 33, support, null)
                .andExpect(status().isOk()));
    var ids = new HashSet<String>();
    for (Object page : List.of(first, second))
      for (Object row : (List<?>) ((Map<?, ?>) page).get("items"))
        assertTrue(ids.add(((Map<?, ?>) row).get("user_id").toString()));
    call("GET", "/users?limit=51", 33, support, null).andExpect(status().isBadRequest());
    call("GET", "/users?q=x", 33, support, null).andExpect(status().isBadRequest());
    call("GET", "/users?role=superadmin", 33, support, null).andExpect(status().isBadRequest());
    call("GET", "/users?from=2030-01-01&until=2020-01-01", 33, support, null)
        .andExpect(status().isBadRequest());
    assertEquals(
        List.of(),
        object(call("GET", "/users?q=zz%25_", 33, support, null).andExpect(status().isOk()))
            .get("items"));
    call("GET", "/users", 1, support, null).andExpect(status().isForbidden());
    call("GET", "/users", 34, login(34), null).andExpect(status().isForbidden());
    call("GET", "/users", 35, login(35), null).andExpect(status().isForbidden());
    call("GET", "/users", 33, support, null, "aal1", 0).andExpect(status().isForbidden());
  }

  @Test
  void m72ReadModelsCannotExposeOrForgePrivateSourceData() throws Exception {
    String support = login(33), moderator = login(32);
    call("GET", "/users", 1, support, null).andExpect(status().isForbidden());
    var supportDetail =
        object(call("GET", "/users/" + u(1), 33, support, null).andExpect(status().isOk()));
    assertNull(supportDetail.get("security_activity"));
    var superDetail =
        object(call("GET", "/users/" + u(1), 31, login(31), null).andExpect(status().isOk()));
    assertFalse(
        ((List<?>) ((Map<?, ?>) superDetail.get("security_activity")).get("events")).isEmpty());
    String text =
        call("GET", "/users/" + u(1), 33, support, null)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    for (String field : List.of("email", "token_hash", "requirements", "image_base64", "statement"))
      assertFalse(text.contains("\"" + field + "\""));
    call("GET", "/users/" + u(1) + "/bookings", 32, moderator, null)
        .andExpect(status().isForbidden());
    call("GET", "/users/" + u(1) + "/bookings", 33, support, null).andExpect(status().isOk());
    call("GET", "/users/ffffffff-ffff-ffff-ffff-ffffffffffff", 33, support, null)
        .andExpect(status().isNotFound());
    assertEquals(
        Integer.valueOf(0),
        data.<Integer>as(
            UUID.fromString(u(1)),
            db ->
                db.sql("select count(*) from admin_private.user_directory")
                    .query(Integer.class)
                    .single()));
    var denied =
        assertThrows(
            org.springframework.dao.DataAccessException.class,
            () ->
                data.as(
                    UUID.fromString(u(1)),
                    db ->
                        db.sql(
                                "insert into"
                                    + " admin_private.user_directory(user_id,display_name,created_at,updated_at)"
                                    + " values(:u,'forged',now(),now())")
                            .param("u", UUID.fromString(u(1)))
                            .update()));
    assertEquals("42501", com.castly.api.SqlFailureKind.sqlState(denied));
    assertThrows(
        org.springframework.dao.DataAccessException.class,
        () ->
            data.as(
                UUID.fromString(u(1)),
                db -> db.sql("delete from admin_private.user_history").update()));
  }

  @Test
  void m72SourceProjectionAndHistoryRollbackAtomically() throws Exception {
    UUID user = UUID.fromString(u(90));
    String support = login(33);
    data.as(
        user,
        db ->
            db.sql("update public.users set display_name='Before rollback' where id=:u")
                .param("u", user)
                .update());
    var before =
        object(call("GET", "/users/" + user, 33, support, null).andExpect(status().isOk()));
    assertThrows(
        IllegalStateException.class,
        () ->
            data.as(
                user,
                db -> {
                  db.sql("update public.users set display_name='Must rollback' where id=:u")
                      .param("u", user)
                      .update();
                  throw new IllegalStateException("fixture rollback");
                }));
    var after = object(call("GET", "/users/" + user, 33, support, null).andExpect(status().isOk()));
    assertEquals(before, after);
    assertEquals(
        1,
        ((List<?>)
                object(call("GET", "/users?q=Before", 33, support, null).andExpect(status().isOk()))
                    .get("items"))
            .size());
  }

  @Test
  void m72ConcurrentSourceChangesKeepProjectionConsistent() throws Exception {
    UUID user = UUID.fromString(u(89));
    try (var workers = Executors.newFixedThreadPool(2)) {
      var go = new CountDownLatch(1);
      var jobs = new ArrayList<Future<?>>();
      for (String name : List.of("Concurrent A", "Concurrent B"))
        jobs.add(
            workers.submit(
                () -> {
                  go.await();
                  return data.as(
                      user,
                      db ->
                          db.sql("update public.users set display_name=:n where id=:u")
                              .param("n", name)
                              .param("u", user)
                              .update());
                }));
      go.countDown();
      for (var job : jobs) job.get(10, TimeUnit.SECONDS);
    }
    String source =
        data.as(
            user,
            db ->
                db.sql("select display_name from public.users where id=:u")
                    .param("u", user)
                    .query(String.class)
                    .single());
    var detail =
        object(call("GET", "/users/" + user, 33, login(33), null).andExpect(status().isOk()));
    assertEquals(source, ((Map<?, ?>) detail.get("account")).get("display_name"));
    assertTrue(((List<?>) detail.get("history")).size() >= 2);
  }

  @Autowired com.castly.trust.VerificationService verification;

  String verificationFixture(int user) throws Exception {
    UUID asset = UUID.randomUUID();
    owner(
        "insert into public.talent_profiles(id,display_name,category_id,city,day_rate) values('"
            + u(user)
            + "','Review fixture','actors','Pune',1000) on conflict do nothing;insert into"
            + " public.portfolio_assets(id,talent_id,path,label) values('"
            + asset
            + "','"
            + u(user)
            + "','"
            + u(user)
            + "/review.jpg','Consented fixture');");
    return verification
        .submit(
            UUID.fromString(u(user)),
            "Consented portfolio review for a synthetic local account.",
            List.of(asset),
            "profile-review-v1")
        .get("id")
        .toString();
  }

  @Test
  void m72VerificationRequiresRosterPermissionFreshMfaAndCurrentRevision() throws Exception {
    String application = verificationFixture(88), superSession = login(31), support = login(33);
    String path = "/users/verifications/" + application;
    call("GET", path, 33, support, null).andExpect(status().isForbidden());
    owner(
        "delete from trust_private.reviewers where user_id='"
            + u(31)
            + "' and scope='verification'");
    call("GET", path, 31, superSession, null).andExpect(status().isForbidden());
    owner(
        "insert into trust_private.reviewers(user_id,scope) values('"
            + u(31)
            + "','verification'),('"
            + u(33)
            + "','verification') on conflict do nothing");
    try {
      call("GET", path, 33, support, null).andExpect(status().isForbidden());
      call("GET", path, 31, superSession, null)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.evidence[0].revision").value(1));
      String body =
          "{\"expected_revision\":1,\"expected_status\":\"PENDING\",\"decision\":\"REJECTED\",\"reason\":\"Portfolio"
              + " review rejection fixture\"}";
      call("POST", path + "/decision", 31, superSession, body, "aal2", 600)
          .andExpect(status().isForbidden());
      call("POST", path + "/decision", 31, superSession, body).andExpect(status().isOk());
      call("POST", path + "/decision", 31, superSession, body).andExpect(status().isConflict());
      call("GET", path, 31, superSession, null)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.history.length()").value(1))
          .andExpect(jsonPath("$.evidence.length()").value(0));
      String query = "/users?verification=REJECTED";
      assertTrue(
          call("GET", query, 33, support, null)
              .andExpect(status().isOk())
              .andReturn()
              .getResponse()
              .getContentAsString()
              .contains(u(88)));
    } finally {
      owner(
          "delete from trust_private.reviewers where user_id in('"
              + u(31)
              + "','"
              + u(33)
              + "') and scope='verification'");
    }
  }

  @Test
  void m72PreviewRechecksRosterAfterStorageWait() throws Exception {
    String application = verificationFixture(84), session = login(31);
    owner(
        "insert into trust_private.reviewers(user_id,scope) values('"
            + u(31)
            + "','verification') on conflict do nothing");
    var detail = verification.adminDetail(UUID.fromString(u(31)), UUID.fromString(application));
    String evidence =
        ((Map<?, ?>) ((List<?>) detail.get("evidence")).getFirst()).get("id").toString();
    String endpoint = "/users/verifications/" + application + "/evidence/" + evidence + "/preview";
    call("POST", endpoint, 33, login(33), "{}").andExpect(status().isForbidden());
    call("POST", endpoint, 31, session, "{}", "aal2", 600).andExpect(status().isForbidden());
    var entered = new CountDownLatch(1);
    var release = new CountDownLatch(1);
    storageReply.set(
        exchange -> {
          entered.countDown();
          try {
            if (!release.await(4, TimeUnit.SECONDS))
              throw new IllegalStateException("fixture release timeout");
          } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
          }
          String encodeHeader =
              Base64.getUrlEncoder()
                  .withoutPadding()
                  .encodeToString(
                      "{\"alg\":\"HS256\"}".getBytes(java.nio.charset.StandardCharsets.UTF_8));
          String encodeClaims =
              Base64.getUrlEncoder()
                  .withoutPadding()
                  .encodeToString(
                      ("{\"exp\":" + Instant.now().plusSeconds(30).getEpochSecond() + "}")
                          .getBytes(java.nio.charset.StandardCharsets.UTF_8));
          return "{\"signedURL\":\""
              + exchange.getRequestURI().getRawPath().substring("/storage/v1".length())
              + "?token="
              + encodeHeader
              + "."
              + encodeClaims
              + ".c2lnbmF0dXJl\"}";
        });
    try (var workers = Executors.newSingleThreadExecutor()) {
      var result = workers.submit(() -> call("POST", endpoint, 31, session, "{}").andReturn());
      try {
        assertTrue(
            entered.await(10, TimeUnit.SECONDS),
            "Authorized request must reach local storage fixture");
        // Only this disposable test connection is owner-authenticated, never the application.
        try (var connection =
                java.sql.DriverManager.getConnection(
                    "jdbc:postgresql://127.0.0.1:55432/castly_spring_test",
                    "postgres",
                    "local-test-only");
            var statement = connection.createStatement()) {
          statement.executeUpdate(
              "delete from trust_private.reviewers where user_id='"
                  + u(31)
                  + "' and scope='verification'");
        }
      } finally {
        release.countDown();
      }
      var response = result.get(10, TimeUnit.SECONDS).getResponse();
      assertEquals(403, response.getStatus());
      assertFalse(response.getContentAsString().contains("token="));
    } finally {
      release.countDown();
      storageReply.set(null);
      owner(
          "delete from trust_private.reviewers where user_id='"
              + u(31)
              + "' and scope='verification'");
    }
  }

  @Test
  void nonAdminAndMfaBypassFail() throws Exception {
    call("POST", "/sessions", 0, null, null).andExpect(status().isUnauthorized());
    call("POST", "/sessions", 1, null, null).andExpect(status().isForbidden());
    call("POST", "/sessions", 31, null, null, "aal1", 0).andExpect(status().isForbidden());
    call("POST", "/sessions", 31, null, null, "aal2", 600).andExpect(status().isForbidden());
    call("POST", "/sessions", 37, null, null).andExpect(status().isForbidden());
    var forged =
        post("/api/v1/admin/sessions")
            .with(
                jwt()
                    .jwt(
                        j ->
                            j.subject(u(31))
                                .claim("aal", "aal2")
                                .claim("session_id", AUTH_SESSION)
                                .claim("user_metadata", Map.of("amr", "totp"))));
    mvc.perform(forged).andExpect(status().isForbidden());
  }

  @Test
  void roleMatrixAndSessionIsolation() throws Exception {
    for (int actor = 32; actor <= 36; actor++) {
      String s = login(actor);
      call("GET", "/me", actor, s, null)
          .andExpect(status().isOk())
          .andExpect(jsonPath("$.permissions").isArray());
      call("GET", "/principals", actor, s, null).andExpect(status().isForbidden());
      call("GET", "/audit", actor, s, null).andExpect(status().isForbidden());
      call(
              "POST",
              "/invitations",
              actor,
              s,
              "{\"user_id\":\""
                  + u(40)
                  + "\",\"roles\":[\"ANALYST\"],\"reason\":\"Permission bypass\"}")
          .andExpect(status().isForbidden());
      call("PATCH", "/principals/" + u(34), actor, s, change("MODERATOR", "active", 1))
          .andExpect(status().isForbidden());
    }
    String s = login(31);
    call("GET", "/principals?limit=2", 31, s, null)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2));
    call("GET", "/me", 32, s, null).andExpect(status().isForbidden());
    call("GET", "/me", 31, UUID.randomUUID().toString(), null).andExpect(status().isForbidden());
  }

  @Test
  void invitationsBoundSingleUseAndNoSuperPromotion() throws Exception {
    String s = login(31), token = invite(s, 40);
    call(
            "POST",
            "/invitations/activate",
            41,
            null,
            "{\"token\":\"" + token + "\",\"reason\":\"Wrong recipient\"}")
        .andExpect(status().isForbidden());
    call(
            "POST",
            "/invitations/activate",
            40,
            null,
            "{\"token\":\"" + token + "\",\"reason\":\"Accept analyst role\"}")
        .andExpect(status().isOk());
    call(
            "POST",
            "/invitations/activate",
            40,
            null,
            "{\"token\":\"" + token + "\",\"reason\":\"Replay invitation\"}")
        .andExpect(status().isForbidden());
    String analyst = login(40);
    call("GET", "/me", 40, analyst, null).andExpect(jsonPath("$.roles[0]").value("ANALYST"));
    call("PATCH", "/principals/" + u(31), 31, s, change("SUPER_ADMIN", "active", 1))
        .andExpect(status().isForbidden());
    call("PATCH", "/principals/" + u(34), 31, s, change("SUPER_ADMIN", "active", 1))
        .andExpect(status().isForbidden());
    call("PATCH", "/principals/" + u(39), 31, s, change("ANALYST", "active", 1))
        .andExpect(status().isForbidden());
  }

  @Test
  void roleChangesInvalidateSessionsAndStaleWriteFails() throws Exception {
    String s = login(31), target = login(34);
    call("PATCH", "/principals/" + u(34), 31, s, change("MODERATOR", "active", 1))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.version").value(2));
    call("GET", "/me", 34, target, null).andExpect(status().isForbidden());
    call("PATCH", "/principals/" + u(34), 31, s, change("ANALYST", "active", 1))
        .andExpect(status().isConflict());
    String fresh = login(34);
    call("PATCH", "/principals/" + u(34), 31, s, change("MODERATOR", "revoked", 2))
        .andExpect(status().isOk());
    call("GET", "/me", 34, fresh, null).andExpect(status().isForbidden());
  }

  @Test
  void mfaRefreshSessionExpiryAndRevocation() throws Exception {
    String s = login(31);
    call("GET", "/me", 31, s, null, "aal2", 600).andExpect(status().isOk());
    call("PATCH", "/principals/" + u(34), 31, s, change("MODERATOR", "active", 1), "aal2", 600)
        .andExpect(status().isForbidden());
    call("DELETE", "/sessions/" + s, 32, login(32), "{\"reason\":\"Foreign session revoke\"}")
        .andExpect(status().isNotFound());
    call("DELETE", "/sessions/" + s, 31, s, "{\"reason\":\"Administrator logout\"}")
        .andExpect(status().isOk());
    call("GET", "/me", 31, s, null).andExpect(status().isForbidden());
    String exp = login(31);
    owner(
        "alter table admin_private.sessions disable trigger session_guard; update"
            + " admin_private.sessions set expires_at=now()-interval '1 minute' where id='"
            + exp
            + "'; alter table admin_private.sessions enable trigger session_guard;");
    call("GET", "/me", 31, exp, null).andExpect(status().isForbidden());
  }

  @Test
  void auditIsMandatoryAppendOnlyAndRedacted() throws Exception {
    String s = login(31);
    String token = invite(s, 40);
    var audit = call("GET", "/audit", 31, s, null).andExpect(status().isOk());
    String body = audit.andReturn().getResponse().getContentAsString();
    assertTrue(body.contains("invitation.created"));
    assertFalse(body.contains(token));
    assertFalse(body.contains(AdminService.hash(token)));
    assertFalse(body.contains("token_hash"));
    assertFalse(body.contains("127.0.0.1"));
    for (String sql :
        List.of(
            "update admin_private.audit set reason='forged'",
            "delete from admin_private.audit",
            "insert into admin_private.role_permissions values('ANALYST','admins.manage')"))
      assertThrows(
          org.springframework.dao.DataAccessException.class,
          () -> data.as(UUID.fromString(u(34)), db -> db.sql(sql).update()));
    assertThrows(
        org.springframework.dao.DataAccessException.class,
        () ->
            data.as(
                UUID.fromString(u(34)),
                db ->
                    db.sql(
                            "insert into"
                                + " admin_private.audit(actor_id,action,request_id,reason,outcome,ip_fingerprint,agent_family)"
                                + " values(private.request_user_id(),'principal.changed',gen_random_uuid(),'Forged"
                                + " source','success','','other')")
                        .update()));
    assertEquals(
        (Object) 0,
        data.as(
            UUID.fromString(u(34)),
            db ->
                db.sql("update admin_private.authorizations set roles=array['SUPER_ADMIN']")
                    .update()));
    assertEquals(
        (Object) 0,
        data.as(
            UUID.fromString(u(34)),
            db ->
                db.sql("select count(*) from admin_private.audit").query(Integer.class).single()));
  }

  @Test
  void sessionFanoutAndPayloadsAreBounded() throws Exception {
    login(31);
    login(31);
    login(31);
    call("POST", "/sessions", 31, null, null).andExpect(status().isTooManyRequests());
    String s = login(32);
    call("GET", "/principals?limit=1000", 32, s, null).andExpect(status().isBadRequest());
    call("POST", "/invitations", 32, s, "x".repeat(17000)).andExpect(status().isPayloadTooLarge());
  }

  @Test
  void concurrentInvitationRedemptionCommitsOnce() throws Exception {
    String token = invite(login(31), 40);
    var identity =
        new AdminIdentity(UUID.fromString(u(40)), UUID.fromString(AUTH_SESSION), Instant.now());
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      Callable<Boolean> action =
          () -> {
            try {
              service.activate(
                  identity,
                  new AdminRequest(UUID.randomUUID(), "fixture", "other"),
                  token,
                  "Concurrent activation");
              return true;
            } catch (Exception e) {
              return false;
            }
          };
      var results = executor.invokeAll(List.of(action, action));
      assertEquals(
          1,
          results.stream()
              .filter(
                  f -> {
                    try {
                      return f.get();
                    } catch (Exception e) {
                      throw new RuntimeException(e);
                    }
                  })
              .count());
    }
  }

  @Test
  void adminTransactionRollbackIncludesAudit() throws Exception {
    String s = login(31);
    assertThrows(
        IllegalStateException.class,
        () ->
            data.as(
                UUID.fromString(u(31)),
                db -> {
                  service.invite(
                      new AdminIdentity(
                          UUID.fromString(u(31)), UUID.fromString(AUTH_SESSION), Instant.now()),
                      UUID.fromString(s),
                      new AdminRequest(UUID.randomUUID(), "fixture", "other"),
                      new AdminController.Invite(
                          UUID.fromString(u(40)), List.of("ANALYST"), "Rollback approval"));
                  throw new IllegalStateException("fixture rollback");
                }));
    String audit =
        call("GET", "/audit", 31, s, null).andReturn().getResponse().getContentAsString();
    assertFalse(audit.contains("invitation.created"));
  }

  @Test
  void authSessionBindingAndPooledIdentityCannotBeReused() throws Exception {
    String session = login(31);
    mvc.perform(
            get("/api/v1/admin/me")
                .header("X-Castly-Admin-Session", session)
                .with(
                    jwt()
                        .jwt(
                            j ->
                                j.subject(u(31))
                                    .claim("aal", "aal2")
                                    .claim("session_id", UUID.randomUUID().toString())
                                    .claim(
                                        "amr",
                                        List.of(
                                            Map.of(
                                                "method",
                                                "totp",
                                                "timestamp",
                                                Instant.now().getEpochSecond()))))))
        .andExpect(status().isForbidden());
    call("GET", "/me", 31, session, null, "aal1", 0).andExpect(status().isForbidden());
    assertEquals(
        "",
        data.as(
            UUID.fromString(u(34)),
            db ->
                db.sql(
                        "select"
                            + " coalesce(nullif(current_setting('request.admin.session',true),''),'')")
                    .query(String.class)
                    .single()));
    assertEquals(
        Boolean.FALSE,
        data.as(
            UUID.fromString(u(34)),
            db ->
                db.sql("select private.admin_permission('admins.manage')")
                    .query(Boolean.class)
                    .single()));
  }

  @Test
  void expiredInvitationAndFailedAuditNeverActivate() throws Exception {
    String session = login(31), token = invite(session, 40);
    owner(
        "alter table admin_private.invitations disable trigger invite_guard; update"
            + " admin_private.invitations set expires_at=now()-interval '1 second' where user_id='"
            + u(40)
            + "'; alter table admin_private.invitations enable trigger invite_guard;");
    call(
            "POST",
            "/invitations/activate",
            40,
            null,
            "{\"token\":\"" + token + "\",\"reason\":\"Expired invitation\"}")
        .andExpect(status().isForbidden());
    assertThrows(
        org.springframework.dao.DataAccessException.class,
        () ->
            service.invite(
                new AdminIdentity(
                    UUID.fromString(u(31)), UUID.fromString(AUTH_SESSION), Instant.now()),
                UUID.fromString(session),
                new AdminRequest(UUID.randomUUID(), "fixture", "other"),
                new AdminController.Invite(UUID.fromString(u(41)), List.of("ANALYST"), "x")));
    assertEquals(
        (Object) 0,
        data.as(
            UUID.fromString(u(41)),
            db ->
                db.sql(
                        "select count(*) from admin_private.invitations where"
                            + " user_id=private.request_user_id()")
                    .query(Integer.class)
                    .single()));
  }

  @Test
  void concurrentRoleChangesUseOptimisticVersion() throws Exception {
    UUID session = UUID.fromString(login(31));
    var identity =
        new AdminIdentity(UUID.fromString(u(31)), UUID.fromString(AUTH_SESSION), Instant.now());
    try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
      Callable<Boolean> update =
          () -> {
            try {
              service.change(
                  identity,
                  session,
                  new AdminRequest(UUID.randomUUID(), "fixture", "other"),
                  UUID.fromString(u(34)),
                  new AdminController.Change(
                      List.of("MODERATOR"), "active", 1, "Concurrent access review"));
              return true;
            } catch (org.springframework.web.server.ResponseStatusException e) {
              assertEquals(409, e.getStatusCode().value());
              return false;
            }
          };
      var results = executor.invokeAll(List.of(update, update));
      assertEquals(
          1,
          results.stream()
              .filter(
                  f -> {
                    try {
                      return f.get();
                    } catch (Exception e) {
                      throw new RuntimeException(e);
                    }
                  })
              .count());
    }
  }

  @Test
  void optInAdminGateAlsoFencesLegacyReviewWithoutGrantingReviewerMembership() throws Exception {
    String session = login(31);
    var identity =
        jwt()
            .jwt(
                j ->
                    j.subject(u(31))
                        .claim("aal", "aal2")
                        .claim("session_id", AUTH_SESSION)
                        .claim(
                            "amr",
                            List.of(
                                Map.of(
                                    "method",
                                    "totp",
                                    "timestamp",
                                    Instant.now().getEpochSecond()))));
    mvc.perform(
            get("/api/v1/admin/subscriptions/promotions")
                .with(identity)
                .header("X-Castly-Admin-Session", session))
        .andExpect(status().isForbidden());
    owner(
        "insert into private.subscription_admins values('" + u(31) + "') on conflict do nothing;");
    mvc.perform(
            get("/api/v1/admin/subscriptions/promotions")
                .with(identity)
                .header("X-Castly-Admin-Session", session))
        .andExpect(status().isOk());
    mvc.perform(get("/api/v1/admin/subscriptions/promotions").with(identity))
        .andExpect(status().isForbidden());
    mvc.perform(
            get("/api/v1/admin/subscriptions/promotions")
                .with(
                    jwt()
                        .jwt(
                            j ->
                                j.subject(u(31))
                                    .claim("aal", "aal1")
                                    .claim("session_id", AUTH_SESSION)))
                .header("X-Castly-Admin-Session", session))
        .andExpect(status().isForbidden());
    var submitted =
        mvc.perform(
                post("/api/v1/subscriptions/promotions/claims")
                    .with(jwt().jwt(j -> j.subject(u(2))))
                    .contentType("application/json")
                    .content(
                        "{\"post_url\":\"https://www.instagram.com/reel/admin-gated-review/\"}"))
            .andExpect(status().isOk());
    String claim = object(submitted).get("id").toString();
    mvc.perform(
            post("/api/v1/admin/subscriptions/promotions/" + claim + "/approve")
                .with(
                    jwt()
                        .jwt(
                            j ->
                                j.subject(u(31))
                                    .claim("aal", "aal2")
                                    .claim("session_id", AUTH_SESSION)
                                    .claim(
                                        "amr",
                                        List.of(
                                            Map.of(
                                                "method",
                                                "totp",
                                                "timestamp",
                                                Instant.now()
                                                    .minusSeconds(600)
                                                    .getEpochSecond())))))
                .header("X-Castly-Admin-Session", session)
                .contentType("application/json")
                .content("{\"reason\":\"Fresh MFA must be required\"}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            post("/api/v1/admin/subscriptions/promotions/" + claim + "/approve")
                .with(identity)
                .header("X-Castly-Admin-Session", session)
                .contentType("application/json")
                .content("{\"reason\":\"Verified local fixture review\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("approved"));
    owner("delete from private.subscription_admins where user_id='" + u(31) + "';");
  }

  @Test
  void integratedLegacyAdminRoutesRequireBothMfaSessionAndExistingRoster() throws Exception {
    String session = login(31);
    var identity =
        jwt()
            .jwt(
                j ->
                    j.subject(u(31))
                        .claim("aal", "aal2")
                        .claim("session_id", AUTH_SESSION)
                        .claim(
                            "amr",
                            List.of(
                                Map.of(
                                    "method",
                                    "totp",
                                    "timestamp",
                                    Instant.now().getEpochSecond()))));
    for (String route :
        List.of(
            "/admin/verification",
            "/admin/moderation",
            "/admin/disputes",
            "/engagement/admin/analytics")) {
      mvc.perform(
              get("/api/v1" + route)
                  .with(identity)
                  .header("X-Castly-Admin-Session", UUID.randomUUID().toString()))
          .andExpect(status().isForbidden());
      mvc.perform(get("/api/v1" + route).with(identity).header("X-Castly-Admin-Session", session))
          .andExpect(status().isForbidden());
    }
    owner(
        "insert into trust_private.reviewers(user_id,scope) values('"
            + u(31)
            + "','verification'),('"
            + u(31)
            + "','moderation'),('"
            + u(31)
            + "','disputes') on conflict do nothing; insert into"
            + " engagement_private.analytics_admins values('"
            + u(31)
            + "') on conflict do nothing;");
    for (String route :
        List.of(
            "/admin/verification",
            "/admin/moderation",
            "/admin/disputes",
            "/engagement/admin/analytics"))
      mvc.perform(get("/api/v1" + route).with(identity).header("X-Castly-Admin-Session", session))
          .andExpect(status().isOk());
    String moderator = login(32);
    mvc.perform(
            get("/api/v1/admin/verification")
                .with(
                    jwt()
                        .jwt(
                            j ->
                                j.subject(u(32))
                                    .claim("aal", "aal2")
                                    .claim("session_id", AUTH_SESSION)
                                    .claim(
                                        "amr",
                                        List.of(
                                            Map.of(
                                                "method",
                                                "totp",
                                                "timestamp",
                                                Instant.now().getEpochSecond())))))
                .header("X-Castly-Admin-Session", moderator))
        .andExpect(status().isForbidden());
    owner(
        "delete from trust_private.reviewers where user_id='"
            + u(31)
            + "'; delete from engagement_private.analytics_admins where user_id='"
            + u(31)
            + "';");
  }

  Map<String, Object> enforcementPayload(long version, String state, int hours) {
    return Map.of(
        "version",
        version,
        "state",
        state,
        "duration_hours",
        hours,
        "reason_code",
        "ACCOUNT_COMPROMISE",
        "explanation",
        "Protective account security hold.",
        "evidence_ref",
        "local:support-case",
        "notes",
        "Confidential local investigation only",
        "denied",
        List.of("discovery"));
  }

  ResultActions accountCommand(
      int admin,
      String session,
      int target,
      String operation,
      Map<String, Object> payload,
      String key)
      throws Exception {
    return call(
        "POST",
        "/users/" + u(target) + "/access",
        admin,
        session,
        json.writeValueAsString(
            Map.of("request_key", key, "operation", operation, "payload", payload)));
  }

  ResultActions accountCommand(
      int admin, String session, int target, String operation, Map<String, Object> payload)
      throws Exception {
    return accountCommand(admin, session, target, operation, payload, UUID.randomUUID().toString());
  }

  String accountState(int admin, String session, int target) throws Exception {
    return object(
            call("GET", "/users/" + u(target) + "/access", admin, session, null)
                .andExpect(status().isOk()))
        .get("state")
        .toString();
  }

  @Test
  void accountAuthorityAndDurationAreEnforcedInTheDatabase() throws Exception {
    String mod = login(32),
        support = login(33),
        ops = login(36),
        finance = login(35),
        analyst = login(34);
    for (var caller :
        List.of(Map.entry(33, support), Map.entry(35, finance), Map.entry(34, analyst)))
      accountCommand(
              caller.getKey(),
              caller.getValue(),
              80,
              "ENFORCE",
              enforcementPayload(0, "TEMPORARILY_SUSPENDED", 1))
          .andExpect(status().isForbidden());
    accountCommand(32, mod, 80, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 169))
        .andExpect(status().isConflict());
    accountCommand(32, mod, 80, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 24))
        .andExpect(status().isOk());
    assertEquals("TEMPORARILY_SUSPENDED", accountState(32, mod, 80));
    accountCommand(32, mod, 80, "ENFORCE", enforcementPayload(1, "TEMPORARILY_SUSPENDED", 168))
        .andExpect(status().isConflict());
    accountCommand(36, ops, 81, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 721))
        .andExpect(status().isConflict());
    accountCommand(36, ops, 81, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 720))
        .andExpect(status().isOk());
    accountCommand(32, mod, 82, "PROPOSE", enforcementPayload(0, "PERMANENTLY_SUSPENDED", 0))
        .andExpect(status().isForbidden());
    accountCommand(
            33,
            support,
            82,
            "ESCALATE",
            Map.of("notes", "Escalate reported behavior for independent review"))
        .andExpect(status().isOk());
    assertEquals("ACTIVE", accountState(33, support, 82));
  }

  @Test
  void accountCommandsRequireRecentMfaAndCannotTargetAdministrators() throws Exception {
    String session = login(31);
    var body =
        json.writeValueAsString(
            Map.of(
                "request_key",
                UUID.randomUUID(),
                "operation",
                "ENFORCE",
                "payload",
                enforcementPayload(0, "TEMPORARILY_SUSPENDED", 1)));
    call("POST", "/users/" + u(80) + "/access", 31, session, body, "aal2", 301)
        .andExpect(status().isForbidden());
    call("POST", "/users/" + u(80) + "/access", 31, session, body, "aal1", 0)
        .andExpect(status().isForbidden());
    accountCommand(31, session, 31, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 1))
        .andExpect(status().isForbidden());
    accountCommand(31, session, 32, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 1))
        .andExpect(status().isForbidden());
  }

  @Test
  void permanentSuspensionAndReinstatementRequireDistinctSuperAdministrators() throws Exception {
    String first = login(31), second = login(39);
    var proposal =
        object(
            accountCommand(
                    31, first, 80, "PROPOSE", enforcementPayload(0, "PERMANENTLY_SUSPENDED", 0))
                .andExpect(status().isOk()));
    assertEquals("ACTIVE", accountState(31, first, 80));
    var approval = Map.<String, Object>of("proposal_id", proposal.get("resource_id"));
    accountCommand(31, first, 80, "APPROVE", approval).andExpect(status().isForbidden());
    accountCommand(39, second, 80, "APPROVE", approval).andExpect(status().isOk());
    assertEquals("PERMANENTLY_SUSPENDED", accountState(31, first, 80));
    accountCommand(31, first, 80, "REINSTATE", enforcementPayload(1, "ACTIVE", 0))
        .andExpect(status().isForbidden());
    var reinstate =
        object(
            accountCommand(31, first, 80, "PROPOSE", enforcementPayload(1, "ACTIVE", 0))
                .andExpect(status().isOk()));
    accountCommand(39, second, 80, "APPROVE", Map.of("proposal_id", reinstate.get("resource_id")))
        .andExpect(status().isOk());
    assertEquals("ACTIVE", accountState(31, first, 80));
  }

  @Test
  void accountCommandsAreIdempotentVersionedAndImmutable() throws Exception {
    String mod = login(32), key = UUID.randomUUID().toString();
    var payload = enforcementPayload(0, "TEMPORARILY_SUSPENDED", 1);
    var first =
        object(accountCommand(32, mod, 80, "ENFORCE", payload, key).andExpect(status().isOk()));
    assertEquals(
        first,
        object(accountCommand(32, mod, 80, "ENFORCE", payload, key).andExpect(status().isOk())));
    accountCommand(32, mod, 80, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 2), key)
        .andExpect(status().isConflict());
    accountCommand(32, mod, 80, "REINSTATE", enforcementPayload(0, "ACTIVE", 0))
        .andExpect(status().isConflict());
    assertEquals(
        Integer.valueOf(0),
        data.<Integer>as(
            UUID.fromString(u(80)),
            db -> db.sql("update enforcement_private.accounts set state='ACTIVE'").update()));
    assertEquals("TEMPORARILY_SUSPENDED", accountState(32, mod, 80));
    assertThrows(
        org.springframework.dao.DataAccessException.class,
        () ->
            data.as(
                UUID.fromString(u(80)),
                db -> db.sql("delete from enforcement_private.events").update()));
    assertEquals(
        Integer.valueOf(1),
        data.<Integer>as(
            UUID.fromString(u(80)),
            db ->
                db.sql("select count(*) from enforcement_private.notices")
                    .query(Integer.class)
                    .single()));
    assertEquals(
        Integer.valueOf(0),
        data.<Integer>as(
            UUID.fromString(u(81)),
            db ->
                db.sql("select count(*) from enforcement_private.notices")
                    .query(Integer.class)
                    .single()));
  }

  @Test
  void temporaryExpiryUsesDatabaseTimeAndPreservesHistory() throws Exception {
    String mod = login(32);
    accountCommand(32, mod, 80, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 1))
        .andExpect(status().isOk());
    assertFalse(
        data.<Boolean>as(
            UUID.fromString(u(80)),
            db ->
                db.sql(
                        "select"
                            + " enforcement_private.allowed(enforcement_private.actor(),'messaging')")
                    .query(Boolean.class)
                    .single()));
    owner(
        "update enforcement_private.accounts set until_at=clock_timestamp()-interval '1 second'"
            + " where user_id='"
            + u(80)
            + "';");
    assertEquals("ACTIVE", accountState(32, mod, 80));
    assertTrue(
        data.<Boolean>as(
            UUID.fromString(u(80)),
            db ->
                db.sql(
                        "select"
                            + " enforcement_private.allowed(enforcement_private.actor(),'messaging')")
                    .query(Boolean.class)
                    .single()));
    assertEquals(
        Integer.valueOf(1),
        data.<Integer>as(
            UUID.fromString(u(80)),
            db ->
                db.sql("select count(*) from enforcement_private.decisions")
                    .query(Integer.class)
                    .single()));
  }

  ResultActions ownAppeal(int user, String operation, Map<String, Object> payload)
      throws Exception {
    return mvc.perform(
        post("/api/v1/account/appeals")
            .with(jwt().jwt(j -> j.subject(u(user))))
            .contentType("application/json")
            .content(
                json.writeValueAsString(
                    Map.of(
                        "request_key",
                        UUID.randomUUID(),
                        "operation",
                        operation,
                        "payload",
                        payload))));
  }

  @Test
  void appealsRequireOwnershipDeadlinesIndependentReviewAndDoNotLiftRestrictions()
      throws Exception {
    String mod = login(32), ops = login(36);
    var result =
        object(
            accountCommand(
                    32, mod, 80, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 24))
                .andExpect(status().isOk()));
    var appeal =
        Map.<String, Object>of(
            "decision_id",
            result.get("resource_id"),
            "statement",
            "Please independently review this protective hold.",
            "evidence_ref",
            "local:new-case");
    ownAppeal(81, "APPEAL_SUBMIT", appeal).andExpect(status().isConflict());
    var submitted = object(ownAppeal(80, "APPEAL_SUBMIT", appeal).andExpect(status().isOk()));
    ownAppeal(80, "APPEAL_SUBMIT", appeal).andExpect(status().isConflict());
    assertEquals("TEMPORARILY_SUSPENDED", accountState(32, mod, 80));
    var review =
        Map.<String, Object>of("appeal_id", submitted.get("resource_id"), "appeal_version", 1);
    accountCommand(32, mod, 80, "APPEAL_REVIEW", review).andExpect(status().isForbidden());
    accountCommand(36, ops, 80, "APPEAL_REVIEW", review).andExpect(status().isOk());
    var decision = new HashMap<String, Object>(enforcementPayload(1, "ACTIVE", 0));
    decision.putAll(
        Map.of(
            "appeal_id",
            submitted.get("resource_id"),
            "appeal_version",
            2,
            "outcome",
            "OVERTURNED",
            "resolution",
            "Independent evidence supports reinstatement."));
    accountCommand(
            36,
            ops,
            80,
            "APPEAL_DECIDE",
            Map.of(
                "appeal_id",
                submitted.get("resource_id"),
                "appeal_version",
                2,
                "outcome",
                "OVERTURNED",
                "resolution",
                "Resolution without the mandatory decision evidence must rollback."))
        .andExpect(status().isConflict());
    assertEquals("TEMPORARILY_SUSPENDED", accountState(36, ops, 80));
    var forbiddenPermanent = new HashMap<String, Object>(decision);
    forbiddenPermanent.put("state", "PERMANENTLY_SUSPENDED");
    forbiddenPermanent.put("outcome", "MODIFIED");
    accountCommand(36, ops, 80, "APPEAL_DECIDE", forbiddenPermanent)
        .andExpect(status().isForbidden());
    assertEquals("TEMPORARILY_SUSPENDED", accountState(36, ops, 80));
    accountCommand(36, ops, 80, "APPEAL_DECIDE", decision).andExpect(status().isOk());
    assertEquals("ACTIVE", accountState(36, ops, 80));
    owner(
        "update enforcement_private.decisions set notified_at=clock_timestamp()-interval '31 days'"
            + " where id='"
            + result.get("resource_id")
            + "';");
    ownAppeal(80, "APPEAL_SUBMIT", appeal).andExpect(status().isConflict());
  }

  @Test
  void suspensionSerializesWithBookingCreationAndPreservesCounterpartyObligations()
      throws Exception {
    owner(
        "insert into"
            + " public.talent_profiles(id,display_name,category_id,city,day_rate,bio,skills,published)"
            + " values('"
            + u(80)
            + "','Concurrency fixture','actors','Pune',1000,'Fixture','{}',true) on conflict(id) do"
            + " update set published=true;");
    String mod = login(32);
    var entered = new java.util.concurrent.CountDownLatch(1);
    var release = new java.util.concurrent.CountDownLatch(1);
    var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      var booking =
          executor.submit(
              () ->
                  data.as(
                      UUID.fromString(u(1)),
                      db -> {
                        var row =
                            ActorDatabase.one(
                                db.sql(
                                        "insert into"
                                            + " public.bookings(client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget)"
                                            + " values(:c,:t,'Serial"
                                            + " obligation',current_date+2,'Pune','Concurrency"
                                            + " fixture',1000) returning id")
                                    .param("c", UUID.fromString(u(1)))
                                    .param("t", UUID.fromString(u(80))));
                        entered.countDown();
                        try {
                          if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS))
                            throw new IllegalStateException("Release timeout");
                        } catch (InterruptedException e) {
                          Thread.currentThread().interrupt();
                          throw new RuntimeException(e);
                        }
                        return row;
                      }));
      assertTrue(entered.await(10, java.util.concurrent.TimeUnit.SECONDS));
      var hold =
          executor.submit(
              () ->
                  accountCommand(
                          32, mod, 80, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 1))
                      .andExpect(status().isOk()));
      // Observe the real PostgreSQL lock waiter, rather than depending on a scheduler sleep.
      long deadline = System.nanoTime() + java.time.Duration.ofSeconds(5).toNanos();
      boolean waiting = false;
      while (System.nanoTime() < deadline && !waiting) {
        waiting =
            data.as(
                UUID.fromString(u(1)),
                db ->
                    db.sql(
                            "select exists(select 1 from pg_locks where locktype='advisory' and not"
                                + " granted)")
                        .query(Boolean.class)
                        .single());
        Thread.onSpinWait();
      }
      assertTrue(waiting, "Restriction must wait for the business transaction's account lock");
      assertFalse(hold.isDone());
      release.countDown();
      var existing = booking.get(10, java.util.concurrent.TimeUnit.SECONDS);
      hold.get(10, java.util.concurrent.TimeUnit.SECONDS);
      assertEquals(
          Integer.valueOf(1),
          data.<Integer>as(
              UUID.fromString(u(1)),
              db ->
                  db.sql("select count(*) from public.bookings where id=:b")
                      .param("b", UUID.fromString(existing.get("id").toString()))
                      .query(Integer.class)
                      .single()));
      assertThrows(
          org.springframework.dao.DataAccessException.class,
          () ->
              data.as(
                  UUID.fromString(u(1)),
                  db ->
                      db.sql(
                              "insert into"
                                  + " public.bookings(client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget)"
                                  + " values(:c,:t,'Blocked new"
                                  + " request',current_date+2,'Pune','Isolated concurrency"
                                  + " fixture',1000)")
                          .param("c", UUID.fromString(u(1)))
                          .param("t", UUID.fromString(u(80)))
                          .update()));
      assertEquals(
          Integer.valueOf(1),
          data.<Integer>as(
              UUID.fromString(u(1)),
              db ->
                  db.sql("update public.bookings set status='cancelled' where id=:b")
                      .param("b", UUID.fromString(existing.get("id").toString()))
                      .update()));
    } finally {
      release.countDown();
      executor.shutdownNow();
    }
  }

  @Test
  void appealReopeningRequiresNewEvidenceAndIndependentDetermination() throws Exception {
    String mod = login(32), ops = login(36);
    var decision =
        object(
            accountCommand(
                    32, mod, 80, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 24))
                .andExpect(status().isOk()));
    var submitted =
        object(
            ownAppeal(
                    80,
                    "APPEAL_SUBMIT",
                    Map.of(
                        "decision_id",
                        decision.get("resource_id"),
                        "statement",
                        "Please review this case with independent evidence.",
                        "evidence_ref",
                        "local:initial"))
                .andExpect(status().isOk()));
    String id = submitted.get("resource_id").toString();
    ownAppeal(80, "APPEAL_WITHDRAW", Map.of("appeal_id", id, "appeal_version", 1))
        .andExpect(status().isOk());
    ownAppeal(
            80,
            "APPEAL_REOPEN_REQUEST",
            Map.of(
                "appeal_id",
                id,
                "appeal_version",
                2,
                "statement",
                "Significant new evidence available for independent review.",
                "evidence_ref",
                "local:initial"))
        .andExpect(status().isConflict());
    ownAppeal(
            80,
            "APPEAL_REOPEN_REQUEST",
            Map.of(
                "appeal_id",
                id,
                "appeal_version",
                2,
                "statement",
                "Significant new evidence available for independent review.",
                "evidence_ref",
                "local:significant-new"))
        .andExpect(status().isOk());
    accountCommand(
            32,
            mod,
            80,
            "APPEAL_REOPEN",
            Map.of("appeal_id", id, "appeal_version", 3, "significant", true))
        .andExpect(status().isForbidden());
    accountCommand(
            36,
            ops,
            80,
            "APPEAL_REOPEN",
            Map.of("appeal_id", id, "appeal_version", 3, "significant", false))
        .andExpect(status().isConflict());
    accountCommand(
            36,
            ops,
            80,
            "APPEAL_REOPEN",
            Map.of("appeal_id", id, "appeal_version", 3, "significant", true))
        .andExpect(status().isOk());
    assertEquals("TEMPORARILY_SUSPENDED", accountState(36, ops, 80));
  }

  void seededRestrictedTalent() throws Exception {
    owner(
        "insert into"
            + " public.talent_profiles(id,display_name,category_id,city,day_rate,bio,skills,published)"
            + " values('"
            + u(80)
            + "','Concurrency fixture','actors','Pune',1000,'Fixture','{}',true) on conflict(id) do"
            + " update set published=true;");
  }

  void assertMutationSerialized(
      java.util.function.Function<org.springframework.jdbc.core.simple.JdbcClient, Object> mutation)
      throws Exception {
    String mod = login(32);
    var entered = new java.util.concurrent.CountDownLatch(1);
    var release = new java.util.concurrent.CountDownLatch(1);
    var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
    try {
      var business =
          executor.submit(
              () ->
                  data.as(
                      UUID.fromString(u(80)),
                      db -> {
                        Object result = mutation.apply(db);
                        entered.countDown();
                        try {
                          if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS))
                            throw new IllegalStateException("Release timeout");
                        } catch (InterruptedException e) {
                          Thread.currentThread().interrupt();
                          throw new RuntimeException(e);
                        }
                        return result;
                      }));
      assertTrue(entered.await(10, java.util.concurrent.TimeUnit.SECONDS));
      var hold =
          executor.submit(
              () ->
                  accountCommand(
                          32, mod, 80, "ENFORCE", enforcementPayload(0, "TEMPORARILY_SUSPENDED", 1))
                      .andExpect(status().isOk()));
      boolean waiting = false;
      long deadline = System.nanoTime() + java.time.Duration.ofSeconds(5).toNanos();
      while (System.nanoTime() < deadline && !waiting) {
        waiting =
            data.as(
                UUID.fromString(u(1)),
                db ->
                    db.sql(
                            "select exists(select 1 from pg_locks where locktype='advisory' and not"
                                + " granted)")
                        .query(Boolean.class)
                        .single());
        Thread.onSpinWait();
      }
      assertTrue(waiting, "Restriction must serialize with the actual business trigger");
      assertFalse(hold.isDone());
      release.countDown();
      business.get(10, java.util.concurrent.TimeUnit.SECONDS);
      hold.get(10, java.util.concurrent.TimeUnit.SECONDS);
      assertThrows(
          org.springframework.dao.DataAccessException.class,
          () -> data.as(UUID.fromString(u(80)), mutation));
    } finally {
      release.countDown();
      executor.shutdownNow();
    }
  }

  @Test
  void restrictionSerializesWithPublicProfilePublication() throws Exception {
    seededRestrictedTalent();
    assertMutationSerialized(
        db ->
            db.sql("update public.talent_profiles set published=true where id=:u")
                .param("u", UUID.fromString(u(80)))
                .update());
  }

  @Test
  void restrictionSerializesWithMessageSending() throws Exception {
    seededRestrictedTalent();
    owner(
        "insert into"
            + " public.bookings(client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget,status)"
            + " values('"
            + u(1)
            + "','"
            + u(80)
            + "','Existing message obligation',current_date+2,'Pune','Isolated concurrency"
            + " fixture',1000,'accepted');insert into public.conversations(client_id,talent_id)"
            + " values('"
            + u(1)
            + "','"
            + u(80)
            + "') on conflict do nothing;");
    UUID conversation =
        data.as(
            UUID.fromString(u(80)),
            db ->
                db.sql("select id from public.conversations where client_id=:c and talent_id=:t")
                    .param("c", UUID.fromString(u(1)))
                    .param("t", UUID.fromString(u(80)))
                    .query(UUID.class)
                    .single());
    assertMutationSerialized(
        db ->
            db.sql(
                    "insert into public.messages(conversation_id,sender_id,body)"
                        + " values(:c,:u,'Local concurrency fixture')")
                .param("c", conversation)
                .param("u", UUID.fromString(u(80)))
                .update());
    assertEquals(
        Integer.valueOf(1),
        data.<Integer>as(
            UUID.fromString(u(1)),
            db ->
                db.sql(
                        "insert into public.messages(conversation_id,sender_id,body)"
                            + " values(:c,:u,'Counterparty retains existing access')")
                    .param("c", conversation)
                    .param("u", UUID.fromString(u(1)))
                    .update()));
  }

  @Test
  void restrictionSerializesWithBookingAcceptance() throws Exception {
    seededRestrictedTalent();
    owner(
        "insert into"
            + " public.bookings(id,client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget)"
            + " values('74000000-0000-0000-0000-000000000001','"
            + u(1)
            + "','"
            + u(80)
            + "','Acceptance race',current_date+2,'Pune','Isolated concurrency fixture',1000) on"
            + " conflict do nothing;insert into"
            + " public.bookings(id,client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget)"
            + " values('74000000-0000-0000-0000-000000000002','"
            + u(1)
            + "','"
            + u(80)
            + "','Second acceptance race',current_date+2,'Pune','Isolated concurrency"
            + " fixture',1000) on conflict do nothing;");
    assertMutationSerialized(
        db -> {
          // A fresh requested row is necessary for each acceptance attempt; no status reset bypass.
          var requested =
              ActorDatabase.rows(
                  db.sql(
                          "select id from public.bookings where client_id=:c and talent_id=:t and"
                              + " status='requested' order by id limit 1")
                      .param("c", UUID.fromString(u(1)))
                      .param("t", UUID.fromString(u(80))));
          if (requested.isEmpty())
            throw new IllegalStateException("Missing requested booking fixture");
          return db.sql("update public.bookings set status='accepted' where id=:b")
              .param("b", UUID.fromString(requested.getFirst().get("id").toString()))
              .update();
        });
  }

  @Test
  void permanentAppealOverturnNeedsTwoIndependentSuperAdministrators() throws Exception {
    owner(
        "begin;set local castly.admin_bootstrap_reviewed='M7.1-owner-approved';insert into"
            + " admin_private.principals(user_id,roles,state) values('"
            + u(40)
            + "',array['SUPER_ADMIN'],'active'),('"
            + u(41)
            + "',array['SUPER_ADMIN'],'active');commit;");
    String first = login(31), second = login(39), reviewer = login(40), approver = login(41);
    var proposal =
        object(
            accountCommand(
                    31, first, 80, "PROPOSE", enforcementPayload(0, "PERMANENTLY_SUSPENDED", 0))
                .andExpect(status().isOk()));
    var permanent =
        object(
            accountCommand(
                    39, second, 80, "APPROVE", Map.of("proposal_id", proposal.get("resource_id")))
                .andExpect(status().isOk()));
    var appeal =
        object(
            ownAppeal(
                    80,
                    "APPEAL_SUBMIT",
                    Map.of(
                        "decision_id",
                        permanent.get("resource_id"),
                        "statement",
                        "Independent review requested with significant account evidence.",
                        "evidence_ref",
                        "local:permanent-appeal"))
                .andExpect(status().isOk()));
    var review =
        Map.<String, Object>of("appeal_id", appeal.get("resource_id"), "appeal_version", 1);
    accountCommand(31, first, 80, "APPEAL_REVIEW", review).andExpect(status().isForbidden());
    accountCommand(39, second, 80, "APPEAL_REVIEW", review).andExpect(status().isForbidden());
    accountCommand(40, reviewer, 80, "APPEAL_REVIEW", review).andExpect(status().isOk());
    var payload = new HashMap<String, Object>(enforcementPayload(1, "ACTIVE", 0));
    payload.putAll(
        Map.of(
            "appeal_id",
            appeal.get("resource_id"),
            "appeal_version",
            2,
            "outcome",
            "OVERTURNED",
            "resolution",
            "Independent appeal evidence supports reinstatement."));
    var overturn =
        object(
            accountCommand(40, reviewer, 80, "APPEAL_DECIDE", payload).andExpect(status().isOk()));
    assertEquals("PERMANENTLY_SUSPENDED", accountState(31, first, 80));
    var approval = Map.<String, Object>of("proposal_id", overturn.get("resource_id"));
    accountCommand(40, reviewer, 80, "APPROVE", approval).andExpect(status().isForbidden());
    accountCommand(31, first, 80, "APPROVE", approval).andExpect(status().isForbidden());
    accountCommand(41, approver, 80, "APPROVE", approval).andExpect(status().isOk());
    assertEquals("ACTIVE", accountState(41, approver, 80));
  }

  @Test
  void m73DirectoriesRespectSessionsPermissionsAndPrivateSources() throws Exception {
    String support=login(33),analyst=login(34),finance=login(35),superAdmin=login(31);
    call("GET","/operations/health",31,superAdmin,null).andExpect(status().isOk()).andExpect(jsonPath("$.database").value("UP")).andExpect(jsonPath("$.queue_scope").isString());
    call("GET","/operations/health",33,support,null).andExpect(status().isForbidden());
    call("GET","/operations/directory/booking?limit=2",33,support,null).andExpect(status().isOk());
    call("GET","/operations/directory/subscription",33,support,null).andExpect(status().isForbidden());
    call("GET","/operations/directory/booking",34,analyst,null).andExpect(status().isForbidden());
    call("GET","/operations/directory/subscription",35,finance,null).andExpect(status().isOk());
    call("GET","/operations/directory/booking?limit=51",31,superAdmin,null).andExpect(status().isBadRequest());
    call("GET","/operations/directory/booking?reference=bad",31,superAdmin,null).andExpect(status().isBadRequest());
    call("GET","/operations/directory/booking?from=2020-01-01&until=2025-01-01",31,superAdmin,null).andExpect(status().isBadRequest());
    call("GET","/operations/directory/booking",33,UUID.randomUUID().toString(),null).andExpect(status().isForbidden());
    call("GET","/operations/directory/booking",33,support,null,"aal1",0).andExpect(status().isForbidden());
    call("PATCH","/operations/directory/booking/"+UUID.randomUUID(),31,superAdmin,"{\"status\":\"completed\"}").andExpect(status().isMethodNotAllowed());
  }

  String m73Case(String session) throws Exception {
    String request=json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"category","user","resource_id",u(2),"priority","NORMAL"));
    return object(call("POST","/operations/cases",31,session,request).andExpect(status().isOk())).get("id").toString();
  }

  @Test
  void m73CasesAreIdempotentGuardedAuditedAndConfidential() throws Exception {
    String s=login(31),analyst=login(34),key=UUID.randomUUID().toString();
    String input=json.writeValueAsString(Map.of("request_key",key,"category","user","resource_id",u(2),"priority","NORMAL"));
    var created=object(call("POST","/operations/cases",31,s,input).andExpect(status().isOk()));
    String id=created.get("id").toString();
    assertEquals(id,object(call("POST","/operations/cases",31,s,input).andExpect(status().isOk())).get("id"));
    call("POST","/operations/cases",31,s,input.replace("NORMAL","HIGH")).andExpect(status().isConflict());
    call("POST","/operations/cases",31,s,input,"aal2",400).andExpect(status().isForbidden());
    call("GET","/operations/cases/"+id,34,analyst,null).andExpect(status().isForbidden());
    String assign=json.writeValueAsString(Map.of("version",1,"status","ASSIGNED","assigned_to",u(33),"priority","HIGH"));
    call("PATCH","/operations/cases/"+id,31,s,assign).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2));
    call("POST","/operations/cases",31,s,input).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id)).andExpect(jsonPath("$.priority").value("HIGH"));
    call("PATCH","/operations/cases/"+id,31,s,assign).andExpect(status().isConflict());
    String n=json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"note","Confidential synthetic investigation only"));
    call("POST","/operations/cases/"+id+"/notes",31,s,n).andExpect(status().isOk());
    call("POST","/operations/cases/"+id+"/notes",31,s,n).andExpect(status().isOk());
    var detail=object(call("GET","/operations/cases/"+id,31,s,null).andExpect(status().isOk()));
    assertEquals(1,((List<?>)detail.get("notes")).size());assertEquals(2,((List<?>)detail.get("history")).size());
    assertTrue(call("GET","/audit?limit=50",31,s,null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString().contains("support.note.appended"));
  }

  @Test
  void m73CaseConcurrencyHasOneWinnerAndPreservesAssignment() throws Exception {
    String s=login(31),other=login(36),id=m73Case(s);
    String change=json.writeValueAsString(Map.of("version",1,"status","ASSIGNED","assigned_to",u(33),"priority","NORMAL"));
    var start=new CountDownLatch(1);
    var executor=Executors.newFixedThreadPool(2);
    try {
      var one=executor.submit(()->{start.await();return call("PATCH","/operations/cases/"+id,31,s,change).andReturn().getResponse().getStatus();});
      var two=executor.submit(()->{start.await();return call("PATCH","/operations/cases/"+id,36,other,change).andReturn().getResponse().getStatus();});
      start.countDown();var statuses=new ArrayList<>(List.of(one.get(15,TimeUnit.SECONDS),two.get(15,TimeUnit.SECONDS)));Collections.sort(statuses);assertEquals(List.of(200,409),statuses);
    } finally {executor.shutdownNow();}
  }

  @Test
  void m73CaseCannotAssignRevokedOrSkipResolution() throws Exception {
    String s=login(31),id=m73Case(s);
    call("PATCH","/operations/cases/"+id,31,s,json.writeValueAsString(Map.of("version",1,"status","ASSIGNED","assigned_to",u(37),"priority","HIGH"))).andExpect(status().isForbidden());
    call("PATCH","/operations/cases/"+id,31,s,json.writeValueAsString(Map.of("version",1,"status","CLOSED","assigned_to",u(33),"priority","HIGH"))).andExpect(status().isConflict());
    call("GET","/operations/cases/"+id,31,s,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.version").value(1)).andExpect(jsonPath("$.history.length()").value(1));
  }

  @Test
  void m73PrivateTrustRequiresRecentMfaAndRosterBeyondAdminRole() throws Exception {
    String s=login(31),id=UUID.randomUUID().toString();
    call("GET","/operations/review/dispute/"+id,31,s,null).andExpect(status().isForbidden());
    call("GET","/operations/review/report/"+id,31,s,null).andExpect(status().isForbidden());
    call("GET","/operations/review/dispute/"+id,31,s,null,"aal2",400).andExpect(status().isForbidden());
    call("POST","/operations/review/dispute/"+id+"/evidence/"+UUID.randomUUID()+"/preview",31,s,null).andExpect(status().isForbidden());
  }

  @Test
  void m74AnalyticsAndExportsSeparateFinanceSuppressSmallCellsAndAudit() throws Exception {
    String s=login(31),a=login(34),f=login(35),support=login(33);
    String dates="?from="+LocalDate.now(ZoneOffset.UTC).minusDays(29)+"&until="+LocalDate.now(ZoneOffset.UTC);
    call("GET","/analytics/marketplace"+dates,34,a,null).andExpect(status().isOk());
    call("GET","/analytics/finance"+dates,34,a,null).andExpect(status().isForbidden());
    call("GET","/analytics/marketplace"+dates,35,f,null).andExpect(status().isForbidden());
    call("GET","/analytics/finance"+dates,35,f,null).andExpect(status().isOk());
    call("GET","/analytics/marketplace"+dates,33,support,null).andExpect(status().isForbidden());
    call("GET","/analytics/marketplace?from=2020-01-01&until=2022-01-01",31,s,null).andExpect(status().isBadRequest());
    String body=json.writeValueAsString(Map.of("from",LocalDate.now(ZoneOffset.UTC).minusDays(29).toString(),"until",LocalDate.now(ZoneOffset.UTC).toString()));
    call("POST","/analytics/finance/export",34,a,body).andExpect(status().isForbidden());
    call("POST","/analytics/marketplace/export",34,a,body,"aal2",400).andExpect(status().isForbidden());
    var export=object(call("POST","/analytics/marketplace/export",34,a,body).andExpect(status().isOk()));
    call("POST","/analytics/growth/export",34,a,body).andExpect(status().isOk());
    String csv=export.get("csv").toString();assertTrue(csv.startsWith("day,kind,status,value,suppressed,updated_at\r\n"));assertFalse(csv.contains("token"));assertFalse(csv.contains("note"));
    assertFalse(call("GET","/analytics/exports/history",35,f,null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString().contains(export.get("id").toString()));
    assertTrue(call("GET","/analytics/exports/history",34,a,null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString().contains(export.get("id").toString()));
  }

  @Test
  void m74CurrentCohortCountersAreAtomicIdempotentAndDeleteAware() throws Exception {
    String ids="'74000000-0000-0000-0000-000000000001','74000000-0000-0000-0000-000000000002','74000000-0000-0000-0000-000000000003','74000000-0000-0000-0000-000000000004','74000000-0000-0000-0000-000000000005'";
    owner("insert into auth.users(id) select unnest(array["+ids+"]::uuid[]) on conflict do nothing; update public.users set created_at='2020-04-01',primary_role='client' where id in("+ids+");");
    // Created dates are immutable source facts in normal API use; late-import owner fixture moves
    // cohort to an historical date. Source projection must reflect this owner reconciliation too.
    String a=login(34);
    var report=object(call("GET","/analytics/growth?from=2020-04-01&until=2020-04-01",34,a,null).andExpect(status().isOk()));
    assertTrue(report.get("semantics").toString().contains("CREATED"));
    var cells=(List<Map<String,Object>>)report.get("cells");
    assertTrue(cells.stream().anyMatch(c->"account".equals(c.get("kind"))&&"client".equals(c.get("status"))&&((Number)c.get("value")).intValue()==5));
    owner("update public.users set display_name=display_name where id in("+ids+");");
    var again=object(call("GET","/analytics/growth?from=2020-04-01&until=2020-04-01",34,a,null).andExpect(status().isOk()));
    assertEquals(report.get("cells"),again.get("cells"));
    owner("delete from auth.users where id='74000000-0000-0000-0000-000000000001';");
    var changed=object(call("GET","/analytics/growth?from=2020-04-01&until=2020-04-01",34,a,null).andExpect(status().isOk()));
    assertTrue(((List<Map<String,Object>>)changed.get("cells")).stream().filter(c->"account".equals(c.get("kind"))).allMatch(c->Boolean.TRUE.equals(c.get("suppressed"))&&c.get("value")==null));
    owner("delete from auth.users where id in("+ids+");");
  }

  @Test
  void m73RosterReviewAndInvestigationPrivacyPreserveExistingDecisions() throws Exception {
    String report=UUID.randomUUID().toString();
    owner("insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) values('"+u(2)+"','Synthetic review subject','actors','Pune',1000,'Synthetic',true) on conflict(id) do update set published=true; insert into public.safety_reports(id,reporter_id,subject_id,target_kind,target_id,category,description) values('"+report+"','"+u(1)+"','"+u(2)+"','user','"+u(2)+"','spam','Synthetic allegation for restricted review');");
    String moderator=login(32),support=login(33),superAdmin=login(31);
    var input=json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"report_id",report,"priority","HIGH"));
    String id=object(call("POST","/operations/investigations",32,moderator,input).andExpect(status().isOk())).get("id").toString();
    call("GET","/operations/investigations/"+id,32,moderator,null).andExpect(status().isOk());
    call("GET","/operations/investigations/"+id,33,support,null).andExpect(status().isForbidden());
    call("GET","/operations/cases/"+id,33,support,null).andExpect(status().isNotFound());
    String note=json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"note","Confidential unverified allegation, not a fraud finding"));
    call("POST","/operations/investigations/"+id+"/notes",32,moderator,note).andExpect(status().isOk());
    call("GET","/operations/review/report/"+report,31,superAdmin,null).andExpect(status().isForbidden());
    owner("insert into trust_private.reviewers(user_id,scope) values('"+u(31)+"','moderation') on conflict do nothing;");
    try {
      call("GET","/operations/review/report/"+report,31,superAdmin,null).andExpect(status().isOk()).andExpect(jsonPath("$.report.description").value("Synthetic allegation for restricted review")).andExpect(jsonPath("$.report.target_snapshot").doesNotExist());
      String decision="{\"decision\":\"dismissed\",\"reason\":\"No supported policy violation in this synthetic fixture\"}";
      call("POST","/operations/review/report/"+report+"/decision",31,superAdmin,decision).andExpect(status().isOk());
      call("POST","/operations/review/report/"+report+"/decision",31,superAdmin,decision).andExpect(status().isOk());
      call("GET","/operations/review/report/"+report,31,superAdmin,null).andExpect(status().isOk()).andExpect(jsonPath("$.decisions.length()").value(1));
      call("POST","/operations/review/report/"+report+"/decision",31,superAdmin,decision.replace("dismissed","warning")).andExpect(status().isConflict());
      call("GET","/operations/directory/report/"+report,31,superAdmin,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.status").value("RESOLVED"));
    } finally {owner("delete from trust_private.reviewers where user_id='"+u(31)+"' and scope='moderation';");}
  }
  @Test
  void m73AssignmentFailsClosedDuringConcurrentAuthorityChange() throws Exception {
    String session=login(31),id=m73Case(session);
    var locked=new CountDownLatch(1);var release=new CountDownLatch(1);var executor=Executors.newSingleThreadExecutor();
    var holder=executor.submit(()->data.as(UUID.fromString(u(33)),db->{db.sql("select pg_advisory_xact_lock(hashtextextended('admin:'||:user,0))").param("user",u(33)).query().singleRow();locked.countDown();try{if(!release.await(15,TimeUnit.SECONDS))throw new IllegalStateException("Fixture release timed out");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}return true;}));
    try {assertTrue(locked.await(5,TimeUnit.SECONDS));
      call("PATCH","/operations/cases/"+id,31,session,json.writeValueAsString(Map.of("version",1,"status","ASSIGNED","assigned_to",u(33),"priority","NORMAL"))).andExpect(status().isConflict());
      call("GET","/operations/cases/"+id,31,session,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.version").value(1)).andExpect(jsonPath("$.history.length()").value(1));
    } finally {release.countDown();holder.get(10,TimeUnit.SECONDS);executor.shutdownNow();}
  }
  @Test
  void m74CombinedPeriodsAndSeriesRespectTheExistingBffResponseBudget() throws Exception {
    owner("insert into admin_private.metric_cells(day,kind,status,value) select current_date-i,'booking','BUDGET_FIXTURE_'||s,5 from generate_series(0,599) i cross join generate_series(1,3) s;");
    try {
      String session=login(34);
      call("GET","/analytics/marketplace?from="+LocalDate.now(ZoneOffset.UTC).minusDays(299)+"&until="+LocalDate.now(ZoneOffset.UTC),34,session,null).andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.detail").value("Report exceeds the safe response budget; choose a shorter period"));
    } finally {owner("delete from admin_private.metric_cells where status like 'BUDGET_FIXTURE_%';");}
  }
  @Test
  void m734BoundedWorkloadRetainsSeparatePermissionsAndExcludesClosedCases() throws Exception {
    String session=login(31),analyst=login(34),support=login(33);
    String id=m73Case(session);
    var workload=object(call("GET","/operations/workload",31,session,null).andExpect(status().isOk()));
    assertEquals("UTC",workload.get("timezone"));
    assertEquals(LocalDate.now(ZoneOffset.UTC).plusDays(6).toString(),workload.get("until"));
    assertTrue(((List<?>)workload.get("upcoming")).size()<=25);
    assertTrue(((List<Map<String,Object>>)workload.get("unassigned")).stream().anyMatch(r->id.equals(r.get("id"))));
    assertFalse(workload.toString().contains("note"));
    call("GET","/operations/workload",34,analyst,null).andExpect(status().isForbidden());
    call("GET","/operations/workload",33,support,null).andExpect(status().isForbidden());
    call("GET","/operations/workload",31,UUID.randomUUID().toString(),null).andExpect(status().isForbidden());
    call("GET","/operations/workload",31,session,null,"aal1",0).andExpect(status().isForbidden());
    call("PATCH","/operations/cases/"+id,31,session,json.writeValueAsString(Map.of("version",1,"status","ASSIGNED","assigned_to",u(33),"priority","NORMAL"))).andExpect(status().isOk());
    var assigned=object(call("GET","/operations/workload",31,session,null).andExpect(status().isOk()));
    assertFalse(((List<Map<String,Object>>)assigned.get("unassigned")).stream().anyMatch(r->id.equals(r.get("id"))));
  }

  @Test
  void m734LifetimeInventoryIsSuppressedAndDoesNotFollowCreationPeriod() throws Exception {
    String analyst=login(34);
    var first=object(call("GET","/analytics/executive?from=2020-01-01&until=2020-01-01",34,analyst,null).andExpect(status().isOk()));
    var second=object(call("GET","/analytics/executive?from=2021-01-01&until=2021-01-01",34,analyst,null).andExpect(status().isOk()));
    assertEquals(first.get("inventory"),second.get("inventory"));
    var inventory=(List<Map<String,Object>>)first.get("inventory");assertFalse(inventory.isEmpty());
    for(var metric:inventory) {
      assertTrue(List.of("account","talent").contains(metric.get("kind")));
      if(Boolean.TRUE.equals(metric.get("suppressed"))) assertNull(metric.get("value"));
      else assertTrue(((Number)metric.get("value")).longValue()>=5);
      assertFalse(metric.containsKey("id"));
    }
    call("GET","/analytics/executive?from=2020-01-01&until=2020-01-01",33,login(33),null).andExpect(status().isForbidden());
  }

  @Test
  void m734UpcomingAndRelatedDisputesUseRealSourceFactsAndRls() throws Exception {
    String booking=UUID.randomUUID().toString(),dispute=UUID.randomUUID().toString();
    owner("insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) values('"+u(2)+"','Synthetic actor','actors','Pune',1000,'Test',true) on conflict(id) do nothing; insert into public.bookings(id,client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget,status) values('"+booking+"','"+u(1)+"','"+u(2)+"','Editorial',current_date+1,'Pune','Synthetic bounded workload regression',1000,'accepted'); insert into public.booking_disputes(id,booking_id,owner_id,counterparty_id,statement,consent_version) values('"+dispute+"','"+booking+"','"+u(1)+"','"+u(2)+"','Synthetic private statement must not leak to workload','dispute-text-v1');");
    String adminSession=login(31),supportSession=login(33);
    var workload=object(call("GET","/operations/workload",31,adminSession,null).andExpect(status().isOk()));
    assertTrue(((List<Map<String,Object>>)workload.get("upcoming")).stream().anyMatch(r->booking.equals(r.get("id"))));
    var allowed=object(call("GET","/operations/directory/booking/"+booking,31,adminSession,null).andExpect(status().isOk()));
    assertTrue(((List<Map<String,Object>>)allowed.get("related_disputes")).stream().anyMatch(r->dispute.equals(r.get("id"))));
    assertFalse(allowed.toString().contains("Synthetic private statement"));
    var hidden=object(call("GET","/operations/directory/booking/"+booking,33,supportSession,null).andExpect(status().isOk()));
    assertEquals(List.of(),hidden.get("related_disputes"));
  }

  @BeforeEach void resetSupportFixtureQuotas() throws Exception {
    // Test-only isolation: each synthetic test starts a fresh quota window; production limits stay intact.
    owner("delete from trust_private.rate_limits where operation like 'support.%';");
  }
  ResultActions ownerSupport(String method,String path,int user,String body) throws Exception {
    var r=request(org.springframework.http.HttpMethod.valueOf(method),"/api/v1/support"+path).with(jwt().jwt(j->j.subject(u(user))));
    if(body!=null)r.contentType("application/json").content(body);return mvc.perform(r);
  }
  String assignedSupport(String session) throws Exception {
    String id=m73Case(session);
    call("PATCH","/operations/cases/"+id,31,session,json.writeValueAsString(Map.of("version",1,"status","ASSIGNED","assigned_to",u(33),"priority","NORMAL"))).andExpect(status().isOk());return id;
  }
  @Test void supportConversationUsesDedicatedParticipantsAndNeverExposesInternalNotes() throws Exception {
    String manager=login(31),support=login(33),id=assignedSupport(manager);
    String note=json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"note","Confidential evidence analysis, never participant-visible"));
    call("POST","/operations/cases/"+id+"/notes",31,manager,note).andExpect(status().isOk());
    String reply=json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"body","A genuine human support response for the owner","information_request",true));
    call("POST","/operations/cases/"+id+"/messages",33,support,reply).andExpect(status().isOk());
    call("GET","/operations/cases/"+id+"/messages",31,manager,null).andExpect(status().isForbidden());
    call("POST","/operations/cases/"+id+"/messages",33,support,reply,"aal2",400).andExpect(status().isForbidden());
    ownerSupport("GET","/cases/"+id+"/messages",1,null).andExpect(status().isNotFound());
    String history=ownerSupport("GET","/cases/"+id+"/messages",2,null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    assertTrue(history.contains("A genuine human support response"));assertFalse(history.contains("Confidential evidence analysis"));assertFalse(history.contains("sender_id"));
    call("GET","/operations/cases/"+id,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.notes[0].note").value("Confidential evidence analysis, never participant-visible"));
    call("GET","/operations/cases/"+id+"/sla",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.first_response_at").isNotEmpty());
    ownerSupport("GET","/cases",2,null).andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.id=='"+id+"')].unread").value(org.hamcrest.Matchers.hasItem(true)));
    ownerSupport("POST","/cases/"+id+"/read",2,null).andExpect(status().isOk());
    owner("do $$begin if exists(select 1 from admin_private.case_notes where case_id='"+id+"' and note like '%Confidential evidence%') then raise exception 'Sensitive payload persisted in metadata';end if;end$$;");
  }
  @Test void supportConcurrentReplyRetriesCreateOneBodyAndNotification() throws Exception {
    String manager=login(31),support=login(33),id=assignedSupport(manager);
    String reply=json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"body","Same intentional reply after a lost response","information_request",false));
    var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
    try {
      var a=pool.submit(()->{start.await();return object(call("POST","/operations/cases/"+id+"/messages",33,support,reply).andExpect(status().isOk())).get("id");});
      var b=pool.submit(()->{start.await();return object(call("POST","/operations/cases/"+id+"/messages",33,support,reply).andExpect(status().isOk())).get("id");});
      start.countDown();assertEquals(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS));
    }finally{pool.shutdownNow();}
    call("POST","/operations/cases/"+id+"/messages",33,support,reply.replace("Same intentional","Different intentional")).andExpect(status().isConflict());
    owner("do $$begin if (select count(*) from support_private.messages where case_id='"+id+"')<>1 or (select count(*) from support_private.alerts where case_id='"+id+"')<>1 then raise exception 'Duplicate support artifacts';end if;end$$;");
  }
  @Test void supportSlaRequiresARealInformationRequestAndOwnerResponseResumesIt() throws Exception {
    String manager=login(31),support=login(33),id=assignedSupport(manager);
    call("PATCH","/operations/cases/"+id,31,manager,json.writeValueAsString(Map.of("version",2,"status","IN_PROGRESS","assigned_to",u(33),"priority","URGENT"))).andExpect(status().isOk());
    String waiting=json.writeValueAsString(Map.of("version",3,"status","WAITING_FOR_USER","assigned_to",u(33),"priority","URGENT"));
    call("PATCH","/operations/cases/"+id,31,manager,waiting).andExpect(status().isConflict());
    call("POST","/operations/cases/"+id+"/messages",33,support,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"body","Please provide the requested information","information_request",true))).andExpect(status().isOk());
    call("PATCH","/operations/cases/"+id,31,manager,waiting).andExpect(status().isOk());
    call("GET","/operations/cases/"+id+"/sla",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.paused_at").isNotEmpty()).andExpect(jsonPath("$.critical_monitoring").value(true));
    ownerSupport("POST","/cases/"+id+"/messages",2,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"body","Here is the requested information"))).andExpect(status().isOk());
    call("GET","/operations/cases/"+id+"/sla",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.paused_at").isEmpty()).andExpect(jsonPath("$.paused_seconds").isNumber());
  }
  @Test void supportStaffGrantAndRevocationCannotExpandTrustRostersOrTransferOwnerHistory() throws Exception {
    String manager=login(31),id=assignedSupport(manager);
    call("POST","/operations/cases/"+id+"/staff",31,manager,json.writeValueAsString(Map.of("staff_id",u(31),"revoke",false,"request_key",UUID.randomUUID()))).andExpect(status().isOk());
    call("GET","/operations/cases/"+id+"/messages",31,manager,null).andExpect(status().isOk());
    call("POST","/operations/cases/"+id+"/staff",31,manager,json.writeValueAsString(Map.of("staff_id",u(31),"revoke",true,"request_key",UUID.randomUUID()))).andExpect(status().isOk());
    call("GET","/operations/cases/"+id+"/messages",31,manager,null).andExpect(status().isForbidden());
    call("POST","/operations/cases/"+id+"/owner",31,manager,json.writeValueAsString(Map.of("owner_id",u(1),"request_key",UUID.randomUUID()))).andExpect(status().isConflict());
    call("POST","/operations/cases/"+id+"/staff",31,manager,json.writeValueAsString(Map.of("staff_id",u(34),"revoke",false,"request_key",UUID.randomUUID()))).andExpect(status().isForbidden());
  }

  String closeSupport(String session,String id) throws Exception {
    int version=2;
    for(String state:List.of("IN_PROGRESS","RESOLVED","CLOSED")) {
      call("PATCH","/operations/cases/"+id,31,session,json.writeValueAsString(Map.of("version",version++,"status",state,"assigned_to",u(33),"priority","NORMAL"))).andExpect(status().isOk());
    }
    return id;
  }
  com.zaxxer.hikari.HikariDataSource retentionPool() throws Exception {
    owner("alter role castly_retention_worker login password 'retention-synthetic-only'; update support_private.retention_progress set after_case='00000000-0000-0000-0000-000000000000';");
    var source=new com.zaxxer.hikari.HikariDataSource();source.setJdbcUrl("jdbc:postgresql://127.0.0.1:55432/castly_spring_test");source.setUsername("castly_retention_worker");source.setPassword("retention-synthetic-only");source.setMaximumPoolSize(2);return source;
  }
  @Test void retentionHonorsIndependentHoldsPrivacyApprovalBoundsDryRunAndRetry() throws Exception {
    String manager=login(31),support=login(33),reviewer=login(36),id=assignedSupport(manager);
    call("POST","/operations/cases/"+id+"/messages",33,support,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"body","Synthetic participant data selected for erasure","information_request",false))).andExpect(status().isOk());
    call("POST","/operations/cases/"+id+"/notes",31,manager,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"note","Synthetic confidential case analysis"))).andExpect(status().isOk());
    String request=object(ownerSupport("POST","/cases/"+id+"/privacy",2,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"kind","REDACT_CASE_CONTENT"))).andExpect(status().isOk())).get("id").toString();
    call("POST","/operations/privacy/requests/"+request+"/decision",31,manager,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"approved",true,"code","APPROVED_CONTENT_ERASURE"))).andExpect(status().isOk());
    closeSupport(manager,id);
    String hold=object(call("POST","/operations/privacy/cases/"+id+"/holds",31,manager,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"reason","Synthetic independent legal hold"))).andExpect(status().isOk())).get("id").toString();
    call("POST","/operations/privacy/holds/"+hold+"/release",31,manager,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"reason","Creator must not release this hold"))).andExpect(status().isForbidden());
    try(var source=retentionPool();var worker=new com.castly.support.RetentionWorker(source)) {
      var held=worker.batch(UUID.randomUUID(),100,100,false);assertEquals(0,((Number)held.get("redacted_messages")).intValue());
      call("POST","/operations/privacy/holds/"+hold+"/release",36,reviewer,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"reason","Independent synthetic release approved"))).andExpect(status().isOk());
      var dry=worker.batch(UUID.randomUUID(),100,1,true);assertEquals(0,((Number)dry.get("redacted_messages")).intValue());
      ownerSupport("GET","/cases/"+id+"/messages",2,null).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].redacted").value(false));
      UUID key=UUID.randomUUID();
      // A cursor can reach the end after observing a held case; the following bounded cycle restarts it.
      Map<String,Object> result=worker.batch(key,100,1,false);
      if(((Number)result.get("redacted_messages")).intValue()==0){key=UUID.randomUUID();result=worker.batch(key,100,1,false);}
      assertEquals(1,((Number)result.get("redacted_messages")).intValue());
      assertEquals(result,worker.batch(key,100,1,false));
      assertThrows(IllegalArgumentException.class,()->worker.batch(UUID.randomUUID(),101,1,false));
      worker.batch(UUID.randomUUID(),100,1,false);
      ownerSupport("GET","/cases/"+id+"/messages",2,null).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].redacted").value(true));
      call("GET","/operations/cases/"+id,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.notes[0].note").value("[Content redacted]"));
      var restricted=org.springframework.jdbc.core.simple.JdbcClient.create(source);
      assertThrows(org.springframework.dao.DataAccessException.class,()->restricted.sql("select body from support_private.message_content").query().listOfRows());
      assertThrows(org.springframework.dao.DataAccessException.class,()->restricted.sql("delete from admin_private.audit").update());
      assertThrows(org.springframework.dao.DataAccessException.class,()->restricted.sql("update support_private.legal_holds set reason='forged'").update());
      owner("do $$begin if (select count(*) from support_private.messages where case_id='"+id+"')<>1 or (select count(*) from admin_private.case_notes where case_id='"+id+"')<>1 or (select count(*) from support_private.retention_events where case_id='"+id+"')<>2 then raise exception 'Retention must preserve metadata and audit each redaction';end if;end$$;");
    }finally{owner("alter role castly_retention_worker nologin;");}
  }

  @Test void supportPolicyIsVersionedValidatedAndNeverResetsExistingClocks() throws Exception {
    String manager=login(31),support=login(33),id=assignedSupport(manager);
    var before=object(call("GET","/operations/cases/"+id+"/sla",31,manager,null).andExpect(status().isOk()));
    var policy=object(call("GET","/operations/support-policy",31,manager,null).andExpect(status().isOk()));
    var input=new LinkedHashMap<String,Object>();
    for(String name:List.of("version","first_response_seconds","resolution_seconds","routine_days","investigation_days","evidence_days","analytics_months","export_hours","audit_years"))input.put(name,policy.get(name));
    input.put("reason","Synthetic approved local prospective targets");input.put("first_response_seconds",List.of(3600,14400,90000,172800));
    call("POST","/operations/support-policy",33,support,json.writeValueAsString(input)).andExpect(status().isForbidden());
    call("POST","/operations/support-policy",31,manager,json.writeValueAsString(input),"aal2",400).andExpect(status().isForbidden());
    call("POST","/operations/support-policy",31,manager,json.writeValueAsString(input)).andExpect(status().isOk());
    call("POST","/operations/support-policy",31,manager,json.writeValueAsString(input)).andExpect(status().isConflict());
    var after=object(call("GET","/operations/cases/"+id+"/sla",31,manager,null).andExpect(status().isOk()));
    for(String name:List.of("policy_version","started_at","first_target_seconds","resolution_target_seconds","first_due_at","resolution_due_at"))assertEquals(before.get(name),after.get(name),name);
    input.put("version",((Number)policy.get("version")).longValue()+1);input.put("first_response_seconds",policy.get("first_response_seconds"));
    call("POST","/operations/support-policy",31,manager,json.writeValueAsString(input)).andExpect(status().isOk());
    input.put("analytics_months",0);call("POST","/operations/support-policy",31,manager,json.writeValueAsString(input)).andExpect(status().isBadRequest());
  }
  @Test void supportPrivacyRetainsIndependentReviewAndRejectsUnrelatedAndStaleCallers() throws Exception {
    String manager=login(31),support=login(33),id=assignedSupport(manager),key=UUID.randomUUID().toString();
    String body=json.writeValueAsString(Map.of("request_key",key,"kind","ACCESS_REVIEW"));
    ownerSupport("POST","/cases/"+id+"/privacy",1,body).andExpect(status().isNotFound());
    String request=object(ownerSupport("POST","/cases/"+id+"/privacy",2,body).andExpect(status().isOk())).get("id").toString();
    ownerSupport("POST","/cases/"+id+"/privacy",2,body).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(request));
    ownerSupport("POST","/cases/"+id+"/privacy",2,body.replace("ACCESS_REVIEW","REDACT_CASE_CONTENT")).andExpect(status().isConflict());
    String approve=json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"approved",true,"code","ACCESS_PROVIDED"));
    call("POST","/operations/privacy/requests/"+request+"/decision",33,support,approve).andExpect(status().isForbidden());
    call("POST","/operations/privacy/requests/"+request+"/decision",31,manager,approve,"aal2",400).andExpect(status().isForbidden());
    call("POST","/operations/privacy/requests/"+request+"/decision",31,manager,approve.replace("ACCESS_PROVIDED","APPROVED_CONTENT_ERASURE")).andExpect(status().isConflict());
    call("POST","/operations/privacy/requests/"+request+"/decision",31,manager,approve).andExpect(status().isOk());
    ownerSupport("GET","/cases/"+id+"/privacy",2,null).andExpect(status().isOk()).andExpect(jsonPath("$[0].approved").value(true)).andExpect(jsonPath("$[0].completed_at").isNotEmpty());
    ownerSupport("GET","/cases/"+id+"/privacy",1,null).andExpect(status().isNotFound());
    call("GET","/operations/privacy/cases/"+id,33,support,null).andExpect(status().isForbidden());
    call("GET","/operations/privacy/dry-run?limit=51",31,manager,null).andExpect(status().isBadRequest());
    ownerSupport("POST","/cases/"+id+"/messages",2,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"body","x".repeat(17000)))).andExpect(status().isPayloadTooLarge());
  }

  String erasableSupport(String manager,String support) throws Exception {
    String id=assignedSupport(manager);
    call("POST","/operations/cases/"+id+"/messages",33,support,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"body","Synthetic recoverable body","information_request",false))).andExpect(status().isOk());
    String request=object(ownerSupport("POST","/cases/"+id+"/privacy",2,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"kind","REDACT_CASE_CONTENT"))).andExpect(status().isOk())).get("id").toString();
    call("POST","/operations/privacy/requests/"+request+"/decision",31,manager,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"approved",true,"code","APPROVED_CONTENT_ERASURE"))).andExpect(status().isOk());
    return closeSupport(manager,id);
  }
  @Test void retentionFailureRollsBackContentAuditAndCursorAndSameCommandCanRecover() throws Exception {
    String manager=login(31),support=login(33),id=erasableSupport(manager,support);UUID key=UUID.randomUUID();
    owner("create function support_private.fixture_retention_abort() returns trigger language plpgsql security invoker as $$begin if new.case_id='"+id+"' then raise check_violation using message='Synthetic atomic rollback';end if;return new;end$$;create trigger fixture_abort before insert on support_private.retention_events for each row execute function support_private.fixture_retention_abort();");
    try(var source=retentionPool();var worker=new com.castly.support.RetentionWorker(source)) {
      assertThrows(org.springframework.dao.DataAccessException.class,()->worker.batch(key,100,500,false));
      ownerSupport("GET","/cases/"+id+"/messages",2,null).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].redacted").value(false));
      owner("do $$begin if exists(select 1 from support_private.retention_runs where id='"+key+"') or exists(select 1 from support_private.retention_events where case_id='"+id+"') or exists(select 1 from support_private.retention_progress where after_case<>'00000000-0000-0000-0000-000000000000') then raise exception 'Failed retention transaction partially committed';end if;end$$;drop trigger fixture_abort on support_private.retention_events;drop function support_private.fixture_retention_abort();");
      var recovered=worker.batch(key,100,500,false);assertEquals("COMPLETED",recovered.get("status"));assertEquals(recovered,worker.batch(key,100,500,false));
      ownerSupport("GET","/cases/"+id+"/messages",2,null).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].redacted").value(true));
    }finally{owner("drop trigger if exists fixture_abort on support_private.retention_events;drop function if exists support_private.fixture_retention_abort();alter role castly_retention_worker nologin;");}
  }
  @Test void retentionSkipsConcurrentCaseLockAndRechecksReopeningBeforeErasure() throws Exception {
    String manager=login(31),support=login(33),id=erasableSupport(manager,support);
    try(var source=retentionPool();var worker=new com.castly.support.RetentionWorker(source);
        var connection=java.sql.DriverManager.getConnection("jdbc:postgresql://127.0.0.1:55432/castly_spring_test","postgres","local-test-only")) {
      connection.setAutoCommit(false);
      try(var query=connection.prepareStatement("select support_private.lock_case(?::uuid)")){query.setString(1,id);query.execute();}
      worker.batch(UUID.randomUUID(),100,500,false);
      ownerSupport("GET","/cases/"+id+"/messages",2,null).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].redacted").value(false));
      connection.rollback();
      call("PATCH","/operations/cases/"+id,31,manager,json.writeValueAsString(Map.of("version",5,"status","IN_PROGRESS","assigned_to",u(33),"priority","URGENT"))).andExpect(status().isOk());
      worker.batch(UUID.randomUUID(),100,500,false);worker.batch(UUID.randomUUID(),100,500,false);
      ownerSupport("GET","/cases/"+id+"/messages",2,null).andExpect(status().isOk()).andExpect(jsonPath("$.items[0].redacted").value(false));
      call("GET","/operations/cases/"+id+"/sla",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.closed_at").isEmpty()).andExpect(jsonPath("$.critical_monitoring").value(true));
    }finally{owner("alter role castly_retention_worker nologin;");}
  }

  String coordinationReport() throws Exception {
    String report=UUID.randomUUID().toString();
    owner("insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) values('"+u(2)+"','Synthetic coordination subject','actors','Pune',1000,'Synthetic',true) on conflict(id) do update set published=true;");
    owner("insert into public.safety_reports(id,reporter_id,subject_id,target_kind,target_id,category,description) values('"+report+"','"+u(1)+"','"+u(2)+"','user','"+u(2)+"','spam','Synthetic reported allegation for review coordination "+report+"');");return report;
  }
  String coordinationCase(String session,String report) throws Exception {
    return object(call("POST","/operations/investigations",31,session,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"report_id",report,"priority","NORMAL"))).andExpect(status().isOk())).get("id").toString();
  }
  String coordinationChange(String caseId,String severity) throws Exception {
    return json.writeValueAsString(Map.of("version",1,"assigned_to",u(31),"priority","URGENT","severity",severity,"case_id",caseId,"request_key",UUID.randomUUID(),"reason","Synthetic documented coordination reason; allegation remains unproven"));
  }
  @Test void reviewCoordinationRequiresOriginalRosterRecentMfaAndPrivateReasonWithoutChangingOutcomes() throws Exception {
    String session=login(31),support=login(33),report=coordinationReport(),path="/operations/review/queue/report/"+report;
    owner("delete from trust_private.reviewers where user_id='"+u(31)+"' and scope='moderation';");
    call("GET",path,31,session,null).andExpect(status().isForbidden());
    owner("insert into trust_private.reviewers(user_id,scope) values('"+u(31)+"','moderation');");
    try {
      String caseId=coordinationCase(session,report),body=coordinationChange(caseId,"CRITICAL");
      call("PATCH",path,33,support,body).andExpect(status().isForbidden());
      call("PATCH",path,31,session,body,"aal2",400).andExpect(status().isForbidden());
      call("PATCH",path,31,session,body.replace(u(31),u(33))).andExpect(status().isForbidden());
      call("PATCH",path,31,session,body).andExpect(status().isOk()).andExpect(jsonPath("$.severity").value("CRITICAL")).andExpect(jsonPath("$.version").value(2));
      call("PATCH",path,31,session,body).andExpect(status().isConflict());
      call("GET",path,31,session,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.source_status").value("OPEN")).andExpect(jsonPath("$.history.length()").value(2));
      call("GET","/operations/review/queue/report?severity=CRITICAL&limit=50",31,session,null).andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.resource_id=='"+report+"')].severity").value(org.hamcrest.Matchers.hasItem("CRITICAL")));
      owner("do $$begin if (select status from public.safety_reports where id='"+report+"')<>'OPEN' or (select count(*) from admin_private.case_notes where case_id='"+caseId+"')<>1 then raise exception 'Coordination changed source outcome or committed unauthorized notes';end if;end$$;delete from trust_private.reviewers where user_id='"+u(31)+"' and scope='moderation';");
      owner("do $$begin if exists(select 1 from review_private.tasks where resource_id='"+report+"' and assigned_to is not null) then raise exception 'Revoked roster left an assignment';end if;end$$;");
      call("GET",path,31,session,null).andExpect(status().isForbidden());
    }finally{owner("delete from trust_private.reviewers where user_id='"+u(31)+"' and scope='moderation';");}
  }
  @Test void reviewCoordinationConcurrencyHasOneVersionWinnerAndOneDocumentedReason() throws Exception {
    String session=login(31),report=coordinationReport();
    owner("insert into trust_private.reviewers(user_id,scope) values('"+u(31)+"','moderation') on conflict do nothing;");
    try {
      String caseId=coordinationCase(session,report),path="/operations/review/queue/report/"+report;
      String high=coordinationChange(caseId,"HIGH"),critical=coordinationChange(caseId,"CRITICAL");
      var start=new CountDownLatch(1);var executor=Executors.newFixedThreadPool(2);
      try {
        var a=executor.submit(()->{start.await();return call("PATCH",path,31,session,high).andReturn().getResponse().getStatus();});
        var b=executor.submit(()->{start.await();return call("PATCH",path,31,session,critical).andReturn().getResponse().getStatus();});
        start.countDown();var statuses=new ArrayList<>(List.of(a.get(15,TimeUnit.SECONDS),b.get(15,TimeUnit.SECONDS)));Collections.sort(statuses);assertEquals(List.of(200,409),statuses);
      }finally{executor.shutdownNow();}
      owner("do $$begin if (select count(*) from admin_private.case_notes where case_id='"+caseId+"')<>1 or (select count(*) from review_private.history where resource_id='"+report+"' and action='ADMIN_COORDINATION')<>1 then raise exception 'Losing coordination command committed side effects';end if;end$$;");
    }finally{owner("delete from trust_private.reviewers where user_id='"+u(31)+"' and scope='moderation';");}
  }

  @Test void reviewAssignmentFailsClosedDuringConcurrentAuthorityChangeWithoutCommittingItsReason() throws Exception {
    String session=login(31),report=coordinationReport();
    owner("insert into trust_private.reviewers(user_id,scope) values('"+u(31)+"','moderation'),('"+u(36)+"','moderation') on conflict do nothing;");
    var locked=new CountDownLatch(1);var release=new CountDownLatch(1);var executor=Executors.newSingleThreadExecutor();
    try {
      String caseId=coordinationCase(session,report),path="/operations/review/queue/report/"+report,body=coordinationChange(caseId,"HIGH").replace(u(31),u(36));
      var holder=executor.submit(()->data.as(UUID.fromString(u(36)),db->{db.sql("select pg_advisory_xact_lock(hashtextextended('admin:'||:user,0))").param("user",u(36)).query().singleRow();locked.countDown();try{if(!release.await(15,TimeUnit.SECONDS))throw new IllegalStateException("Synthetic authority lock timed out");}catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new IllegalStateException(interrupted);}return true;}));
      assertTrue(locked.await(10,TimeUnit.SECONDS));
      try{call("PATCH",path,31,session,body).andExpect(status().isConflict());}finally{release.countDown();}
      assertTrue(holder.get(15,TimeUnit.SECONDS));
      call("GET",path,31,session,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.version").value(1));
      owner("do $$begin if exists(select 1 from admin_private.case_notes where case_id='"+caseId+"') then raise exception 'Authority conflict committed confidential reason';end if;end$$;");
      call("PATCH",path,31,session,body).andExpect(status().isOk()).andExpect(jsonPath("$.assigned_to").value(u(36)));
    }finally{release.countDown();executor.shutdownNow();owner("delete from trust_private.reviewers where user_id in('"+u(31)+"','"+u(36)+"') and scope='moderation';");}
  }

  @Test void supportLateFirstResponseBreachSurvivesPriorityChangeClosureAndReopening() throws Exception {
    String manager=login(31),staff=login(33),id=assignedSupport(manager);
    owner("update support_private.case_clock set started_at=clock_timestamp()-interval '2 hours' where case_id='"+id+"';");
    call("PATCH","/operations/cases/"+id,31,manager,json.writeValueAsString(Map.of("version",2,"status","IN_PROGRESS","assigned_to",u(33),"priority","URGENT"))).andExpect(status().isOk());
    var before=object(call("GET","/operations/cases/"+id+"/sla",31,manager,null).andExpect(status().isOk()));assertEquals(true,before.get("first_overdue"));
    call("POST","/operations/cases/"+id+"/messages",33,staff,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"body","A genuine late participant-visible human response","information_request",false))).andExpect(status().isOk());
    call("GET","/operations/cases/"+id+"/sla",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.first_breach").value(true)).andExpect(jsonPath("$.history[0].first_breach").value(true));
    for(var entry:List.of(Map.entry(3,"RESOLVED"),Map.entry(4,"CLOSED"),Map.entry(5,"IN_PROGRESS"))) {
      call("PATCH","/operations/cases/"+id,31,manager,json.writeValueAsString(Map.of("version",entry.getKey(),"status",entry.getValue(),"assigned_to",u(33),"priority","LOW"))).andExpect(status().isOk());
    }
    var reopened=object(call("GET","/operations/cases/"+id+"/sla",31,manager,null).andExpect(status().isOk()));
    assertEquals(before.get("started_at"),reopened.get("started_at"));assertEquals(true,reopened.get("first_breach"));assertEquals(true,reopened.get("first_overdue"));assertNull(reopened.get("closed_at"));assertTrue(((Number)reopened.get("first_response_seconds")).doubleValue()>=7200);
  }

  @Test void reportedTargetPreviewUsesOnlyOriginalSnapshotIndependentRosterAndRecentMfa() throws Exception {
    String session=login(31),support=login(33),report=UUID.randomUUID().toString(),booking=UUID.randomUUID().toString(),conversation=UUID.randomUUID().toString(),message=UUID.randomUUID().toString();
    owner("insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) values('"+u(2)+"','Synthetic evidence subject','actors','Pune',1000,'Synthetic',true) on conflict(id) do update set published=true; insert into public.bookings(id,client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget,status) values('"+booking+"','"+u(1)+"','"+u(2)+"','Synthetic',current_date+1,'Pune','Synthetic booking evidence fixture',1000,'accepted');insert into public.conversations(id,client_id,talent_id) values('"+conversation+"','"+u(1)+"','"+u(2)+"') on conflict(client_id,talent_id) do nothing;");
    // Reuse any existing valid participant conversation without creating additional access.
    owner("select set_config('request.jwt.claim.sub','"+u(2)+"',false);insert into public.messages(id,conversation_id,sender_id,body) select '"+message+"',id,'"+u(2)+"','Synthetic confidential targeted message only' from public.conversations where client_id='"+u(1)+"' and talent_id='"+u(2)+"';select set_config('request.jwt.claim.sub','"+u(1)+"',false);insert into public.safety_reports(id,reporter_id,subject_id,target_kind,target_id,category,description) values('"+report+"','"+u(1)+"','"+u(2)+"','message','"+message+"','harassment','Synthetic report of this specific message snapshot');delete from trust_private.reviewers where user_id='"+u(31)+"' and scope='moderation';");
    String path="/operations/review/report/"+report+"/target-evidence";
    call("POST",path,31,session,"{}").andExpect(status().isForbidden());
    owner("insert into trust_private.reviewers(user_id,scope) values('"+u(31)+"','moderation');");
    try {
      call("POST",path,33,support,"{}").andExpect(status().isForbidden());
      call("POST",path,31,session,"{}","aal2",400).andExpect(status().isForbidden());
      String response=call("POST",path,31,session,"{}").andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.key=='body')].text").value(org.hamcrest.Matchers.hasItem("Synthetic confidential targeted message only"))).andReturn().getResponse().getContentAsString();
      assertFalse(response.contains("object_path"));assertFalse(response.contains("sender_id"));assertFalse(response.contains("conversation_id"));
      owner("do $$begin if (select count(*) from public.trust_audit_logs where resource_id='"+report+"' and action='reported_target.preview_issued')<>1 then raise exception 'Target snapshot authorization audit missing';end if;end$$;update public.safety_reports set status='RESOLVED' where id='"+report+"';");
      call("POST",path,31,session,"{}").andExpect(status().isConflict());
    }finally{owner("delete from trust_private.reviewers where user_id='"+u(31)+"' and scope='moderation';");}
  }

  @SuppressWarnings("unchecked") Map<String,Object> numericWorkload(String session) throws Exception {
    return (Map<String,Object>)object(call("GET","/operations/workload",31,session,null).andExpect(status().isOk())).get("numeric");
  }
  @Test void operationalCountsAreIndependentOfPreviewLimitsAndPreservePausedCriticalAndStickyOverdue() throws Exception {
    String manager=login(31),staff=login(33);var baseline=numericWorkload(manager);
    String id=m73Case(manager);
    assertEquals(((Number)baseline.get("unassigned_cases")).longValue()+1,((Number)numericWorkload(manager).get("unassigned_cases")).longValue());
    owner("update support_private.case_clock set started_at=clock_timestamp()-interval '2 hours' where case_id='"+id+"';");
    call("PATCH","/operations/cases/"+id,31,manager,json.writeValueAsString(Map.of("version",1,"status","ASSIGNED","assigned_to",u(33),"priority","URGENT"))).andExpect(status().isOk());
    var active=numericWorkload(manager);assertEquals(((Number)baseline.get("critical_cases")).longValue()+1,((Number)active.get("critical_cases")).longValue());assertEquals(((Number)baseline.get("overdue_cases")).longValue()+1,((Number)active.get("overdue_cases")).longValue());
    call("GET","/operations/workload",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.overdue[?(@.id=='"+id+"')].priority").value(org.hamcrest.Matchers.hasItem("P0")));
    call("PATCH","/operations/cases/"+id,31,manager,json.writeValueAsString(Map.of("version",2,"status","IN_PROGRESS","assigned_to",u(33),"priority","URGENT"))).andExpect(status().isOk());
    call("POST","/operations/cases/"+id+"/messages",33,staff,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"body","A genuine request for the owner to provide necessary information","information_request",true))).andExpect(status().isOk());
    call("PATCH","/operations/cases/"+id,31,manager,json.writeValueAsString(Map.of("version",3,"status","WAITING_FOR_USER","assigned_to",u(33),"priority","URGENT"))).andExpect(status().isOk());
    var paused=numericWorkload(manager);assertEquals(active.get("critical_cases"),paused.get("critical_cases"));assertEquals(active.get("overdue_cases"),paused.get("overdue_cases"));
    int version=4;for(String state:List.of("IN_PROGRESS","RESOLVED","CLOSED"))call("PATCH","/operations/cases/"+id,31,manager,json.writeValueAsString(Map.of("version",version++,"status",state,"assigned_to",u(33),"priority","URGENT"))).andExpect(status().isOk());
    var closed=numericWorkload(manager);for(String name:List.of("unassigned_cases","overdue_cases","critical_cases"))assertEquals(baseline.get(name),closed.get(name),name);
  }
  @Test void legacySupportHistoryRemainsUnknownAndCannotBeForgedByAnAdministrator() throws Exception {
    String manager=login(31),id=m73Case(manager);
    var before=numericWorkload(manager);
    // Disposable fixture models a case predating reliable response/pause capture.
    owner("update support_private.case_clock set history_complete=false,started_at=clock_timestamp()-interval '30 days' where case_id='"+id+"';");
    call("GET","/operations/cases/"+id+"/sla",31,manager,null).andExpect(status().isOk())
      .andExpect(jsonPath("$.history_complete").value(false)).andExpect(jsonPath("$.first_response_seconds").isEmpty())
      .andExpect(jsonPath("$.resolution_seconds").isEmpty()).andExpect(jsonPath("$.first_overdue").isEmpty()).andExpect(jsonPath("$.resolution_overdue").isEmpty());
    var after=numericWorkload(manager);
    assertEquals(before.get("overdue_cases"),after.get("overdue_cases"));
    assertEquals(((Number)before.get("unknown_history_cases")).longValue()+1,((Number)after.get("unknown_history_cases")).longValue());
    assertThrows(org.springframework.dao.DataAccessException.class,()->data.as(UUID.fromString(u(31)),db->{db.sql("update support_private.case_clock set history_complete=true where case_id=:id").param("id",UUID.fromString(id)).update();return null;}));
    call("PATCH","/operations/cases/"+id,31,manager,json.writeValueAsString(Map.of("version",1,"status","ASSIGNED","assigned_to",u(33),"priority","URGENT"))).andExpect(status().isOk());
    var critical=numericWorkload(manager);assertEquals(((Number)before.get("critical_cases")).longValue()+1,((Number)critical.get("critical_cases")).longValue());
    assertEquals(before.get("overdue_cases"),critical.get("overdue_cases"));
    call("GET","/operations/workload",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.overdue[?(@.id=='"+id+"')]").isEmpty());
  }

  @Test void upcomingNumericBookingCountTracksAcceptanceAndCancellationWithoutCountingThePreview() throws Exception {
    String manager=login(31),booking=UUID.randomUUID().toString();var before=numericWorkload(manager);
    owner("insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) values('"+u(2)+"','Synthetic numeric talent','actors','Pune',1000,'Synthetic',true) on conflict(id) do update set published=true;insert into public.bookings(id,client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget,status) values('"+booking+"','"+u(1)+"','"+u(2)+"','Synthetic',current_date+2,'Pune','Synthetic numeric workload fixture',1000,'accepted');");
    assertEquals(((Number)before.get("upcoming_accepted")).longValue()+1,((Number)numericWorkload(manager).get("upcoming_accepted")).longValue());
    mvc.perform(post("/api/v1/bookings/"+booking+"/cancel").with(jwt().jwt(j->j.subject(u(1))))).andExpect(status().isOk());
    assertEquals(before.get("upcoming_accepted"),numericWorkload(manager).get("upcoming_accepted"));
  }

  @SuppressWarnings("unchecked") @Test void marketplaceRequestCohortsUseActualTransitionsSameDenominatorsPublicDimensionsAndPrivacy() throws Exception {
    String manager=login(31),analyst=login(34);
    // Coherent synthetic source objects exist before the historical request cohort. Never a hosted backfill.
    owner("insert into auth.users(id,raw_user_meta_data) select ('73900000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid,jsonb_build_object('display_name','Synthetic cohort client '||i) from generate_series(1,30)i;update public.users set primary_role='client',created_at='2010-01-01' where id::text like '73900000-%';insert into auth.users(id,raw_user_meta_data) select ('74000000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid,jsonb_build_object('display_name','Synthetic cohort talent '||i) from generate_series(1,6)i;update public.users set primary_role='talent',created_at='2010-01-01' where id::text like '74000000-%';insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published,created_at) select id,display_name,'actors','Public Cohort City',1000,'Synthetic published source',true,'2010-01-01'::timestamptz from public.users where id::text like '74000000-%';");
    for(int n=1;n<=30;n++) {
      String client="73900000-0000-0000-0000-"+String.format("%012d",n),talent="74000000-0000-0000-0000-"+String.format("%012d",1+(n-1)%6),booking=UUID.randomUUID().toString();
      if(n<=10)owner("insert into public.bookings(client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget,created_at) values('"+client+"','"+talent+"','Prior synthetic request',current_date+1,'Private Studio Never Export','Private requirements',1000,'2019-05-01');");
      owner("insert into public.bookings(id,client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget,created_at) values('"+booking+"','"+client+"','"+talent+"','Synthetic cohort',current_date+1,'Private Studio Never Export','Private requirements',1000,'2020-05-02'::timestamptz+interval '1 second'*"+n+");");
      if(n<=12)mvc.perform(post("/api/v1/bookings/"+booking+"/accept").with(jwt().jwt(j->j.subject(talent)))).andExpect(status().isOk());
      if(n<=6){mvc.perform(post("/api/v1/bookings/"+booking+"/completion").with(jwt().jwt(j->j.subject(client)))).andExpect(status().isOk());mvc.perform(post("/api/v1/bookings/"+booking+"/completion").with(jwt().jwt(j->j.subject(talent)))).andExpect(status().isOk());}
      if(n>=13&&n<=17)mvc.perform(post("/api/v1/bookings/"+booking+"/reject").with(jwt().jwt(j->j.subject(talent)))).andExpect(status().isOk());
      if(n>=18&&n<=22)mvc.perform(post("/api/v1/bookings/"+booking+"/cancel").with(jwt().jwt(j->j.subject(client)))).andExpect(status().isOk());
    }
    String path="/analytics/marketplace?from=2020-05-02&until=2020-05-02";
    String response=call("GET",path,34,analyst,null).andExpect(status().isOk()).andExpect(jsonPath("$.request_cohort.metrics.requests.value").value(30)).andExpect(jsonPath("$.request_cohort.metrics.accepted.value").value(12)).andExpect(jsonPath("$.request_cohort.metrics.completed.value").value(6)).andExpect(jsonPath("$.request_cohort.metrics.acceptance_rate.value").value(40.0)).andExpect(jsonPath("$.request_cohort.metrics.completed_rate.value").value(20.0)).andExpect(jsonPath("$.request_cohort.metrics.repeat_client_request_rate.value").value(org.hamcrest.Matchers.closeTo(33.3333,0.00001))).andExpect(jsonPath("$.request_cohort.observation.request_collection_window_closed").value(true)).andExpect(jsonPath("$.request_cohort.observation.outcomes").value("OPEN_OUTCOMES")).andReturn().getResponse().getContentAsString();
    assertTrue(response.contains("Public Cohort City"));assertFalse(response.contains("Private Studio Never Export"));assertFalse(response.contains("Private requirements"));assertFalse(response.contains("73900000-"));assertFalse(response.contains("74000000-"));
    var parsed=json.readValue(response,Map.class);var cohort=(Map<String,Object>)parsed.get("request_cohort");var metrics=(Map<String,Object>)cohort.get("metrics");assertTrue(((Number)((Map<String,Object>)metrics.get("mean_response_seconds")).get("value")).doubleValue()>0);
    // An imported pre-history cancellation has no inferred acceptance or historical response time.
    owner("insert into public.bookings(client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget,status,created_at) values('73900000-0000-0000-0000-000000000001','74000000-0000-0000-0000-000000000001','Legacy synthetic import',current_date+1,'Private Studio Never Export','Private requirements',1000,'cancelled','2020-05-02');");
    call("GET",path,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.request_cohort.metrics.acceptance_rate.status").value("UNAVAILABLE")).andExpect(jsonPath("$.request_cohort.metrics.acceptance_rate.value").isEmpty());
    call("GET","/analytics/marketplace?from=2001-01-01&until=2001-01-01",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.request_cohort.status").value("EMPTY"));
  }

  @Test void marketplaceSupplyUsesCurrentPublicStockRestrictionsExpiryMovesAndSuppression() throws Exception {
    String analyst=login(34),support=login(33),finance=login(35);
    owner("insert into auth.users(id) select ('75700000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid from generate_series(1,9)i;update public.users set primary_role='talent' where id::text like '75700000-%';insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) select id,'Synthetic supply','actors','Supply Fixture Region',1000,'Synthetic public supply',true from public.users where id::text like '75700000-%';insert into auth.users(id) select ('75800000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid from generate_series(1,8)i;update public.users set primary_role='client' where id::text like '75800000-%';insert into public.bookings(client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget,created_at) select ('75800000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid,('75700000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid,'Synthetic demand',current_date+1,'Never publish private project address','Private requirements',1000,'2021-04-01' from generate_series(1,8)i;");
    String path="/analytics/marketplace?from=2021-04-01&until=2021-04-01",cell="$.supply_demand.rows[?(@.label=='Supply Fixture Region')]";
    String response=call("GET",path,34,analyst,null).andExpect(status().isOk()).andExpect(jsonPath(cell+".current_published_talent").value(org.hamcrest.Matchers.hasItem(9))).andExpect(jsonPath(cell+".cohort_requests").value(org.hamcrest.Matchers.hasItem(8))).andExpect(jsonPath(cell+".requests_per_current_talent").value(org.hamcrest.Matchers.hasItem(0.8889))).andReturn().getResponse().getContentAsString();
    assertFalse(response.contains("75700000-"));assertFalse(response.contains("75800000-"));assertFalse(response.contains("Never publish private project address"));
    owner("delete from public.talent_profiles where id='75700000-0000-0000-0000-000000000009';update public.talent_profiles set published=false where id='75700000-0000-0000-0000-000000000001';insert into enforcement_private.capabilities(user_id,denied,until_at,suspended,discovery_until) values('75700000-0000-0000-0000-000000000002',array['discover'],null,true,'infinity');update public.talent_profiles set city='Moved Supply Region' where id='75700000-0000-0000-0000-000000000003';");
    call("GET",path,34,analyst,null).andExpect(status().isOk()).andExpect(jsonPath(cell+".current_published_talent").value(org.hamcrest.Matchers.hasItem(5))).andExpect(jsonPath(cell+".cohort_requests").value(org.hamcrest.Matchers.hasItem(8))).andExpect(jsonPath("$.supply_demand.rows[?(@.label=='Moved Supply Region')]").isEmpty());
    owner("update public.talent_profiles set city='Moved Supply Region' where id='75700000-0000-0000-0000-000000000004';");
    call("GET",path,34,analyst,null).andExpect(status().isOk()).andExpect(jsonPath(cell).isEmpty());
    owner("update enforcement_private.capabilities set discovery_until=now()-interval '1 second' where user_id='75700000-0000-0000-0000-000000000002';");
    call("GET",path,34,analyst,null).andExpect(status().isOk()).andExpect(jsonPath(cell+".current_published_talent").value(org.hamcrest.Matchers.hasItem(5)));
    call("GET",path,33,support,null).andExpect(status().isForbidden());call("GET",path,35,finance,null).andExpect(status().isForbidden());
    call("GET","/analytics/marketplace?from=2002-01-01&until=2002-01-01",34,analyst,null).andExpect(status().isOk()).andExpect(jsonPath("$.supply_demand.rows.length()").value(0));
  }

  @Test void enforcementOperationalInventoryUsesEffectiveExpiryCurrentVersionsAndScopedQueues() throws Exception {
    String manager=login(31),operations=login(36),second=login(39);
    var suspended=object(accountCommand(31,manager,80,"ENFORCE",enforcementPayload(0,"TEMPORARILY_SUSPENDED",24)).andExpect(status().isOk()));
    accountCommand(31,manager,81,"ENFORCE",enforcementPayload(0,"RESTRICTED",24)).andExpect(status().isOk());
    var appeal=object(ownAppeal(80,"APPEAL_SUBMIT",Map.of("decision_id",suspended.get("resource_id"),"statement","Please independently review the synthetic security hold.","evidence_ref","local:inventory-appeal")).andExpect(status().isOk()));
    call("GET","/operations/workload",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.numeric.active_restrictions").value(2)).andExpect(jsonPath("$.numeric.temporary_suspensions").value(1)).andExpect(jsonPath("$.numeric.permanent_suspensions").value(0)).andExpect(jsonPath("$.numeric.pending_appeals").value(1)).andExpect(jsonPath("$.numeric.overdue_appeals").value(0));
    owner("update enforcement_private.accounts set until_at=now()-interval '2 seconds' where user_id='"+u(80)+"';update enforcement_private.capabilities set until_at=now()-interval '2 seconds',discovery_until=now()-interval '2 seconds' where user_id='"+u(80)+"';update enforcement_private.appeals set due_at=now()-interval '2 seconds' where id='"+appeal.get("resource_id")+"';");
    call("GET","/operations/workload",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.numeric.active_restrictions").value(1)).andExpect(jsonPath("$.numeric.temporary_suspensions").value(0)).andExpect(jsonPath("$.numeric.pending_appeals").value(1)).andExpect(jsonPath("$.numeric.overdue_appeals").value(1));
    var proposed=object(accountCommand(31,manager,82,"PROPOSE",enforcementPayload(0,"PERMANENTLY_SUSPENDED",0)).andExpect(status().isOk()));
    call("GET","/operations/workload",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.numeric.pending_permanent_approvals").value(1));
    accountCommand(31,manager,82,"ENFORCE",enforcementPayload(0,"RESTRICTED",24)).andExpect(status().isOk());
    call("GET","/operations/workload",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.numeric.pending_permanent_approvals").value(0));
    accountCommand(39,second,82,"APPROVE",Map.of("version",1,"proposal_id",proposed.get("resource_id"))).andExpect(status().isConflict());
    var current=object(accountCommand(31,manager,83,"PROPOSE",enforcementPayload(0,"PERMANENTLY_SUSPENDED",0)).andExpect(status().isOk()));
    accountCommand(39,second,83,"APPROVE",Map.of("version",0,"proposal_id",current.get("resource_id"))).andExpect(status().isOk());
    call("GET","/operations/workload",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.numeric.permanent_suspensions").value(1)).andExpect(jsonPath("$.numeric.pending_permanent_approvals").value(0));
    call("GET","/operations/workload",36,operations,null).andExpect(status().isOk()).andExpect(jsonPath("$.numeric.active_restrictions").value(3)).andExpect(jsonPath("$.numeric.pending_permanent_approvals").isEmpty());
  }

  @Test void enforcementInventoryConcurrentSameShardSourcesAndIdempotentCommandsDoNotLoseCounts() throws Exception {
    String manager=login(31),operations=login(36);var seen=new HashMap<Long,Integer>();int first=0,second=0;
    for(int target=80;target<=99;target++) {
      String reference=u(target);long shard=data.as(UUID.fromString(u(1)),db->db.sql("select mod(int8and(hashtextextended(:reference,7316),9223372036854775807),16)").param("reference",reference).query(Long.class).single());
      if(seen.containsKey(shard)){first=seen.get(shard);second=target;break;}seen.put(shard,target);
    }
    assertTrue(first>0,"Twenty synthetic subjects must contain a collision across sixteen shards");
    int one=first,two=second;String command=UUID.randomUUID().toString();var start=new CountDownLatch(1);
    try(var pool=Executors.newVirtualThreadPerTaskExecutor()) {
      var a=pool.submit(()->{assertTrue(start.await(10,TimeUnit.SECONDS));return accountCommand(31,manager,one,"ENFORCE",enforcementPayload(0,"RESTRICTED",24),command).andReturn().getResponse().getStatus();});
      var b=pool.submit(()->{assertTrue(start.await(10,TimeUnit.SECONDS));return accountCommand(36,operations,two,"ENFORCE",enforcementPayload(0,"RESTRICTED",24)).andReturn().getResponse().getStatus();});
      start.countDown();assertEquals(200,a.get(20,TimeUnit.SECONDS));assertEquals(200,b.get(20,TimeUnit.SECONDS));
    }
    accountCommand(31,manager,one,"ENFORCE",enforcementPayload(0,"RESTRICTED",24),command).andExpect(status().isOk());
    call("GET","/operations/workload",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.numeric.active_restrictions").value(2));
  }

  @Test void investigationDenialAdapterRequiresTrustAuditAndRecentMfaWithoutLeakingAuditPayloads() throws Exception {
    String manager=login(31),moderator=login(32),support=login(33),finance=login(35);
    call("GET","/principals",32,moderator,null).andExpect(status().isForbidden());
    String base="/operations/investigations/sources/access-denials";
    var page=object(call("GET",base+"?limit=1",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].classification").value("VERIFIED_OBSERVATION")));
    @SuppressWarnings("unchecked") var items=(List<Map<String,Object>>)page.get("items");String ref=items.getFirst().get("reference").toString();
    String body=call("GET",base+"/"+ref,31,manager,null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    for(String secret:List.of("ip_fingerprint","agent_family","actor_id","before_state","after_state",u(32)))assertFalse(body.contains(secret));
    call("GET",base,32,moderator,null).andExpect(status().isForbidden());call("GET",base,33,support,null).andExpect(status().isForbidden());call("GET",base,35,finance,null).andExpect(status().isForbidden());
    call("GET",base,31,manager,null,"aal2",400).andExpect(status().isForbidden());
    call("GET",base+"?limit=51",31,manager,null).andExpect(status().isBadRequest());call("GET",base+"?after=not-a-number",31,manager,null).andExpect(status().isBadRequest());
    call("GET",base+"/9223372036854775808",31,manager,null).andExpect(status().isBadRequest());
    call("POST",base,31,manager,"{}").andExpect(status().isMethodNotAllowed());
  }

  @Test void investigationBookingAndRestrictionAdaptersKeepAllegationsSeparateAndCorrelationScoped() throws Exception {
    String manager=login(31),moderator=login(32);String booking=UUID.randomUUID().toString();
    owner("insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) values('"+u(2)+"','Synthetic source talent','actors','Public source region',1000,'Public fixture',true) on conflict(id) do update set published=true;insert into public.bookings(id,client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget) values('"+booking+"','"+u(1)+"','"+u(2)+"','Synthetic investigation',current_date+1,'Private address not returned','Private requirements not returned',1000);");
    mvc.perform(post("/api/v1/bookings/"+booking+"/cancel").with(jwt().jwt(j->j.subject(u(1)))).contentType("application/json").content("{\"code\":\"SAFETY_CONCERN\",\"explanation\":\"Private voluntary allegation never copied into source view\"}")).andExpect(status().isOk());
    var decision=object(accountCommand(31,manager,2,"ENFORCE",enforcementPayload(0,"RESTRICTED",24)).andExpect(status().isOk()));String reference=decision.get("resource_id").toString();
    String base="/operations/investigations/sources/";
    String observation=call("GET",base+"booking-misconduct/"+booking,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.classification").value("ALLEGATION")).andReturn().getResponse().getContentAsString();
    assertFalse(observation.contains("Private voluntary"));assertFalse(observation.contains("Private address"));assertFalse(observation.contains(u(1)));assertFalse(observation.contains(u(2)));
    call("GET",base+"account-compromise/"+reference,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.classification").value("ADMINISTRATIVE_FINDING"));
    call("GET",base+"restriction-history/"+reference,32,moderator,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.code").value("ACCOUNT_COMPROMISE"));
    String related=call("GET",base+"restriction-history/"+reference+"/related",32,moderator,null).andExpect(status().isOk()).andExpect(jsonPath("$.groups[?(@.source_kind=='billing-anomalies')]").isEmpty()).andExpect(jsonPath("$.groups[?(@.source_kind=='access-denials')]").isEmpty()).andExpect(jsonPath("$.groups[?(@.source_kind=='booking-misconduct')]").isEmpty()).andReturn().getResponse().getContentAsString();
    assertFalse(related.contains(u(2)));assertFalse(related.contains("Protective account security hold"));assertFalse(related.contains("Confidential local investigation"));
    call("GET",base+"booking-misconduct/"+booking,32,moderator,null).andExpect(status().isForbidden());
  }

  @Test void investigationVerificationAdapterRetainsOriginalRosterExpiryAndUnknownHistoricalTime() throws Exception {
    String manager=login(31);String base="/operations/investigations/sources/verification-inconsistencies";
    owner("delete from trust_private.reviewers where user_id='"+u(31)+"' and scope='verification';insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) values('"+u(2)+"','Synthetic observed facts','actors','Public source region',1000,'Original approved facts',true) on conflict(id) do update set bio='Original approved facts';insert into public.creator_verification_badges(user_id,verified_until,portfolio_reviewed,profile_facts) select id,now()+interval '1 day',true,trust_private.review_facts(t) from public.talent_profiles t where id='"+u(2)+"' on conflict(user_id) do update set verified_until=excluded.verified_until,portfolio_reviewed=true,profile_facts=excluded.profile_facts;update public.talent_profiles set bio='Changed current public facts' where id='"+u(2)+"';");
    call("GET",base,31,manager,null).andExpect(status().isForbidden());
    owner("insert into trust_private.reviewers(user_id,scope) values('"+u(31)+"','verification');");
    try {
      call("GET",base+"/"+u(2),31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.recorded_at").isEmpty()).andExpect(jsonPath("$.record.time_status").value("UNAVAILABLE_HISTORICAL_TIME")).andExpect(jsonPath("$.record.code").value("APPROVED_PROFILE_FACTS_CHANGED"));
      owner("delete from trust_private.reviewers where user_id='"+u(31)+"' and scope='verification';");
      call("GET",base+"/"+u(2),31,manager,null).andExpect(status().isForbidden());
      owner("insert into trust_private.reviewers(user_id,scope) values('"+u(31)+"','verification');");
      owner("update public.creator_verification_badges set verified_until=now()-interval '1 second' where user_id='"+u(2)+"';");
      call("GET",base+"/"+u(2),31,manager,null).andExpect(status().isNotFound());
    }finally {owner("delete from trust_private.reviewers where user_id='"+u(31)+"' and scope='verification';");}
  }

  @Test void investigationBillingAdapterReturnsOnlyObservedFailuresAndFinanceScopedCaseReferences() throws Exception {
    UUID actor=UUID.fromString(u(2));String key=com.castly.subscription.GooglePlayService.hash(UUID.randomUUID().toString()),ref=com.castly.subscription.GooglePlayService.hash("Private source provider token");
    assertThrows(org.springframework.web.server.ResponseStatusException.class,()->billing.execute(actor,"VERIFY",key,ref,ref,db->{throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"Private provider failure details never returned");}));
    String operation=data.as(actor,db->{db.sql("select set_config('castly.billing.source','google',true)").query().singleRow();return db.sql("select id::text from billing_private.processing where request_key=:key").param("key",key).query(String.class).single();});
    String manager=login(31),moderator=login(32),finance=login(35),base="/operations/investigations/sources/billing-anomalies";
    call("POST","/operations/billing/"+operation+"/cases",35,finance,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"priority","NORMAL","note","Private finance finding must not appear in source adapter"))).andExpect(status().isOk());
    String response=call("GET",base+"/"+operation,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.state").value("RETRYABLE_FAILURE")).andExpect(jsonPath("$.record.classification").value("VERIFIED_OBSERVATION")).andExpect(jsonPath("$.related_cases.length()").value(1)).andReturn().getResponse().getContentAsString();
    for(String hidden:List.of(ref,key,"Private finance finding","Private provider failure","subject_user","provider_ref","payload_digest"))assertFalse(response.contains(hidden));
    call("GET",base,32,moderator,null).andExpect(status().isForbidden());call("GET",base,35,finance,null).andExpect(status().isForbidden());
    call("GET",base+"?after=forged",31,manager,null).andExpect(status().isBadRequest());
    billing.execute(actor,"VERIFY",key,ref,ref,db->true);
    call("GET",base+"/"+operation,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.state").value("SUCCEEDED")).andExpect(jsonPath("$.record.code").value("PRIOR_PROCESSING_FAILURE_RECORDED")).andExpect(jsonPath("$.timeline[?(@.event=='RETRYABLE_FAILURE')]").isNotEmpty());
  }

  @Test void duplicateInvestigationCreationIsConcurrentSafeWithoutExpandingReviewAuthority() throws Exception {
    String manager=login(31),moderator=login(32),support=login(33),report=coordinationReport();
    String first=json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"report_id",report,"priority","NORMAL")),second=json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"report_id",report,"priority","NORMAL"));
    var start=new CountDownLatch(1);var winner=new java.util.concurrent.atomic.AtomicInteger();var id=new java.util.concurrent.atomic.AtomicReference<String>();
    try(var executor=Executors.newVirtualThreadPerTaskExecutor()) {
      var a=executor.submit(()->{assertTrue(start.await(10,TimeUnit.SECONDS));var result=call("POST","/operations/investigations",31,manager,first);int status=result.andReturn().getResponse().getStatus();if(status==200){winner.set(31);id.set(object(result).get("id").toString());}return status;});
      var b=executor.submit(()->{assertTrue(start.await(10,TimeUnit.SECONDS));var result=call("POST","/operations/investigations",32,moderator,second);int status=result.andReturn().getResponse().getStatus();if(status==200){winner.set(32);id.set(object(result).get("id").toString());}return status;});
      start.countDown();var states=new ArrayList<>(List.of(a.get(20,TimeUnit.SECONDS),b.get(20,TimeUnit.SECONDS)));Collections.sort(states);assertEquals(List.of(200,409),states);
    }
    call("POST","/operations/investigations",winner.get(),winner.get()==31?manager:moderator,winner.get()==31?first:second).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(id.get()));
    call("POST","/operations/investigations",33,support,first).andExpect(status().isForbidden());
    owner("do $$begin if(select count(*) from admin_private.support_cases where category='investigation' and resource_id='"+report+"')<>1 then raise exception 'Duplicate investigation committed';end if;if(select count(*) from admin_private.case_events where case_id='"+id.get()+"')<>1 then raise exception 'Failed duplicate leaked case history';end if;end$$;");
  }

  @TestFactory java.util.stream.Stream<DynamicTest> eachDedicatedReportHasItsOwnSchemaAndAuditedCsv() throws Exception {
    String session=login(31),from=java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(6).toString(),until=java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();
    call("GET","/report-templates",31,session,null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(12));
    return com.castly.admin.ReportTemplateDefinitions.all().stream().map(definition->DynamicTest.dynamicTest(definition.id(),()->{
      var result=object(call("GET","/report-templates/"+definition.id()+"?from="+from+"&until="+until,31,session,null).andExpect(status().isOk()).andExpect(jsonPath("$.template.id").value(definition.id())).andExpect(jsonPath("$.schema_version").value("castly.report-templates.v1")));
      @SuppressWarnings("unchecked") var items=(List<Map<String,Object>>)result.get("rows");var keys=new java.util.LinkedHashSet<>(definition.columns().stream().map(com.castly.admin.ReportTemplateDefinitions.Column::key).toList());
      for(var row:items)assertEquals(keys,row.keySet(),definition.id()+" must match its declared dedicated schema");
      var exported=object(call("POST","/report-templates/"+definition.id()+"/export",31,session,json.writeValueAsString(Map.of("from",from,"until",until))).andExpect(status().isOk()).andExpect(jsonPath("$.template_id").value(definition.id())));
      String csv=exported.get("csv").toString();assertTrue(csv.startsWith(String.join(",",keys)+"\r\n"));assertEquals("castly-"+definition.id()+"-"+from+".csv",exported.get("filename"));
      for(String hidden:List.of("purchase_token","provider_ref","identity_document","message_body","note_content"))assertFalse(csv.contains(hidden));
      String id=exported.get("id").toString();owner("do $$begin if not exists(select 1 from admin_private.report_exports e join admin_private.audit a on a.target_id=e.id and a.action='report.exported' where e.id='"+id+"' and e.report='"+definition.id()+"') then raise exception 'Dedicated export lacks immutable source audit';end if;end$$;");
    }));
  }

  @Test void dedicatedReportReadExportIntersectionRecentMfaAndFiltersFailClosed() throws Exception {
    String manager=login(31),analyst=login(34),finance=login(35),operations=login(36),support=login(33),day=java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString(),range="?from="+day+"&until="+day,body=json.writeValueAsString(Map.of("from",day,"until",day));
    call("GET","/report-templates/user-growth",31,manager,null).andExpect(status().isBadRequest());
    call("GET","/report-templates",34,analyst,null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(9)).andExpect(jsonPath("$.items[?(@.id=='verified-financial-metrics')]").isEmpty());
    call("GET","/report-templates",35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(2));call("GET","/report-templates",33,support,null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    for(String method:List.of("GET","POST")){
      call(method,"/report-templates/verified-financial-metrics"+(method.equals("GET")?range:"/export"),34,analyst,method.equals("GET")?null:body).andExpect(status().isForbidden());
      call(method,"/report-templates/user-growth"+(method.equals("GET")?range:"/export"),35,finance,method.equals("GET")?null:body).andExpect(status().isForbidden());
    }
    call("GET","/report-templates/operational-health"+range,36,operations,null).andExpect(status().isOk());call("POST","/report-templates/operational-health/export",36,operations,body).andExpect(status().isForbidden());
    var before=call("GET","/analytics/exports/history",31,manager,null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    call("POST","/report-templates/user-growth/export",31,manager,body,"aal2",400).andExpect(status().isForbidden());
    assertEquals(before,call("GET","/analytics/exports/history",31,manager,null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    call("GET","/report-templates/verified-financial-metrics"+range+"&status=ACTIVE",31,manager,null).andExpect(status().isBadRequest());
    call("GET","/report-templates/user-growth"+range+"&classification=UNKNOWN",31,manager,null).andExpect(status().isBadRequest());
    call("GET","/report-templates/subscription-performance"+range+"&classification=PAID_VERIFIED",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UNAVAILABLE")).andExpect(jsonPath("$.rows[0].membership_grants").isEmpty());
    call("GET","/report-templates/user-growth?from="+day+"&until="+java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(1),31,manager,null).andExpect(status().isBadRequest());
    call("GET","/report-templates/user-growth?from=0001-01-01&until=0001-01-02",31,manager,null).andExpect(status().isBadRequest());
  }

  @Test void dedicatedFinancialAmountsStayUnavailableAndSourcePermissionRevocationHidesPriorExportMetadata() throws Exception {
    String manager=login(31),finance=login(35),day=java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();
    String path="/report-templates/verified-financial-metrics";
    call("GET",path+"?from="+day+"&until="+day,35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UNAVAILABLE")).andExpect(jsonPath("$.rows.length()").value(9)).andExpect(jsonPath("$.rows[?(@.amount!=null)]").isEmpty());
    String exported=object(call("POST",path+"/export",35,finance,json.writeValueAsString(Map.of("from",day,"until",day))).andExpect(status().isOk())).get("id").toString();
    call("GET","/analytics/exports/history",35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id=='"+exported+"')]").isNotEmpty());
    call("PATCH","/principals/"+u(35),31,manager,change("ANALYST","active",1)).andExpect(status().isOk());String analyst=login(35);
    call("GET","/analytics/exports/history",35,analyst,null).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id=='"+exported+"')]").isEmpty());
    call("GET",path+"?from="+day+"&until="+day,35,analyst,null).andExpect(status().isForbidden());
    owner("do $$begin if not exists(select 1 from admin_private.report_exports where id='"+exported+"') then raise exception 'Revocation deleted immutable export history';end if;end$$;");
  }

  @Test void dedicatedMembershipReportRequiresFiveOwnersAndNeverCallsActiveGrantsPaidSales() throws Exception {
    String finance=login(35);
    owner("insert into auth.users(id) select ('76300000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid from generate_series(1,5)i;insert into public.subscription_grants(user_id,entitlement,source,source_key,starts_at,expires_at) select id,'creator_pro','legacy','legacy:dedicated-report:'||id,'2021-04-02','2030-01-01' from public.users where id::text like '76300000-%';insert into public.subscription_grants(user_id,entitlement,source,source_key,starts_at,expires_at) select '76300000-0000-0000-0000-000000000001','creator_pro','google_play','google:'||encode(sha256(convert_to('synthetic-duplicate-owner-'||i,'UTF8')),'hex'),'2021-04-03','2030-01-01' from generate_series(1,5)i;");
    String response=call("GET","/report-templates/subscription-performance?from=2021-04-02&until=2021-04-03",35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.rows[?(@.classification=='LEGACY')].membership_grants").value(org.hamcrest.Matchers.hasItem(5))).andExpect(jsonPath("$.rows[?(@.classification=='UNKNOWN')].availability").value(org.hamcrest.Matchers.hasItem("SUPPRESSED"))).andExpect(jsonPath("$.rows[?(@.classification=='UNKNOWN')].membership_grants").value(org.hamcrest.Matchers.hasItem(org.hamcrest.Matchers.nullValue()))).andReturn().getResponse().getContentAsString();
    assertFalse(response.contains("76300000-"));assertFalse(response.contains("source_key"));assertFalse(response.contains("provider_ref"));
    call("GET","/report-templates/verified-financial-metrics?from=2021-04-02&until=2021-04-03",35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.rows[?(@.amount!=null)]").isEmpty());
  }

  @Test void dedicatedBookingExportNeutralizesPublicLabelFormulaAndExcludesPrivateBookingFields() throws Exception {
    String manager=login(31);
    owner("insert into auth.users(id) select ('76400000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid from generate_series(1,5)i;update public.users set primary_role='client' where id::text like '76400000-%';insert into auth.users(id) select ('76500000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid from generate_series(1,5)i;update public.users set primary_role='talent' where id::text like '76500000-%';insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) select id,'Synthetic CSV talent','actors','=HYPERLINK(\"https://example.test\")',1000,'Public fixture',true from public.users where id::text like '76500000-%';insert into public.bookings(client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget,created_at) select ('76400000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid,('76500000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid,'Synthetic CSV export',current_date+1,'Private exact address never exported','Private production requirements never exported',88888,'2021-04-04' from generate_series(1,5)i;");
    String csv=object(call("POST","/report-templates/booking-performance/export",31,manager,"{\"from\":\"2021-04-04\",\"until\":\"2021-04-04\"}").andExpect(status().isOk())).get("csv").toString();
    assertTrue(csv.contains("\"'=HYPERLINK"));assertFalse(csv.contains("\"=HYPERLINK"));
    for(String secret:List.of("Private exact address","Private production requirements","88888","76400000-","76500000-"))assertFalse(csv.contains(secret));
  }

  @Test void dedicatedReportRowBudgetRejectsLargeWindowBeforeExportAuditCommit() throws Exception {
    String session=login(31),from=java.time.LocalDate.now(java.time.ZoneOffset.UTC).minusDays(365).toString(),until=java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString();
    var before=call("GET","/analytics/exports/history",31,session,null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    call("GET","/report-templates/engagement-retention?from="+from+"&until="+until,31,session,null).andExpect(status().isUnprocessableEntity());
    call("POST","/report-templates/engagement-retention/export",31,session,json.writeValueAsString(Map.of("from",from,"until",until))).andExpect(status().isUnprocessableEntity());
    assertEquals(before,call("GET","/analytics/exports/history",31,session,null).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
  }

  @Test void engagementWindowsAreDistinctSuppressedScopedAndWithdrawnTransactionally() throws Exception {
    String analyst=login(34),support=login(33),finance=login(35);
    owner("insert into engagement_private.events(subject_key,day,event) select lpad((i+7500)::text,64,'0'),'2020-09-01','search' from generate_series(1,12)i;insert into engagement_private.events(subject_key,day,event) select lpad((i+7500)::text,64,'0'),'2020-09-07','profile' from generate_series(1,6)i;insert into engagement_private.events(subject_key,day,event) values(lpad('7501',64,'0'),'2020-09-07','save');");
    String path="/analytics/engagement?from=2020-09-07&until=2020-09-07";
    String body=call("GET",path,34,analyst,null).andExpect(status().isOk())
      .andExpect(jsonPath("$.engagement_windows.series[0].metrics.dau.value").value(6))
      .andExpect(jsonPath("$.engagement_windows.series[0].metrics.wau.value").value(12))
      .andExpect(jsonPath("$.engagement_windows.series[0].metrics.mau.value").value(12))
      .andExpect(jsonPath("$.engagement_windows.series[0].metrics.weekly_returning.value").value(6))
      .andExpect(jsonPath("$.engagement_windows.series[0].metrics.weekly_frequency.value").value(1.5))
      .andExpect(jsonPath("$.engagement_windows.series[0].metrics.wau.status").value("PARTIAL"))
      .andReturn().getResponse().getContentAsString();
    assertFalse(body.contains("subject_key"));assertFalse(body.contains("00000000007501"));
    call("GET",path,33,support,null).andExpect(status().isForbidden());call("GET",path,35,finance,null).andExpect(status().isForbidden());
    owner("delete from engagement_private.events where subject_key=lpad('7501',64,'0');");
    call("GET",path,34,analyst,null).andExpect(status().isOk()).andExpect(jsonPath("$.engagement_windows.series[0].metrics.wau.value").value(11)).andExpect(jsonPath("$.engagement_windows.series[0].metrics.weekly_returning.value").value(5));
    owner("delete from engagement_private.events where subject_key=lpad('7502',64,'0');");
    call("GET",path,34,analyst,null).andExpect(status().isOk()).andExpect(jsonPath("$.engagement_windows.series[0].metrics.weekly_returning.status").value("SUPPRESSED")).andExpect(jsonPath("$.engagement_windows.series[0].metrics.weekly_returning.value").isEmpty());
  }

  String analyticsPreferences(boolean consent) throws Exception {
    var body=new LinkedHashMap<String,Object>();body.put("timezone","UTC");body.put("quiet_start",22);body.put("quiet_end",8);
    for(String key:List.of("push_bookings","push_messages","email_transactional","email_optional","reminders","saved_alerts","reengagement"))body.put(key,false);
    body.put("analytics",consent);return json.writeValueAsString(body);
  }
  @Test void prospectiveRegistrationConsentUsesActualIdentityAndMaturityAndWithdrawsAllLinkage() throws Exception {
    UUID actor=UUID.randomUUID();owner("insert into auth.users(id) values('"+actor+"');");
    mvc.perform(put("/api/v1/engagement/preferences").with(jwt().jwt(j->j.subject(actor.toString()))).contentType("application/json").content(analyticsPreferences(true))).andExpect(status().isOk());
    String key=data.as(actor,db->db.sql("select current_setting('castly.phase6.subject')").query(String.class).single());
    owner("do $$begin if not exists(select 1 from engagement_analytics.registrations where user_id='"+actor+"' and subject_key='"+key+"' and eligible) then raise exception 'Prospective registration consent binding missing';end if;end$$;");
    String analyst=login(34),day=LocalDate.now(ZoneOffset.UTC).toString();
    String body=call("GET","/analytics/engagement?from="+day+"&until="+day,34,analyst,null).andExpect(status().isOk())
      .andExpect(jsonPath("$.registration_retention.series[0].metrics.d1.status").value("UNAVAILABLE"))
      .andExpect(jsonPath("$.registration_retention.series[0].metrics.d1.reason").value(org.hamcrest.Matchers.startsWith("IMMATURE")))
      .andReturn().getResponse().getContentAsString();
    assertFalse(body.contains(key));assertFalse(body.contains(actor.toString()));
    assertThrows(org.springframework.dao.DataAccessException.class,()->data.as(actor,db->{db.sql("update engagement_analytics.registrations set eligible=true").update();return null;}));
    mvc.perform(put("/api/v1/engagement/preferences").with(jwt().jwt(j->j.subject(actor.toString()))).contentType("application/json").content(analyticsPreferences(false))).andExpect(status().isOk());
    owner("do $$begin if exists(select 1 from engagement_analytics.registrations where user_id='"+actor+"') then raise exception 'Withdrawn registration linkage retained';end if;end$$;");
  }
  @Test void concurrentAnalyticsIdentityLockFailsClosedWithoutPartialConsentMutation() throws Exception {
    UUID actor=UUID.randomUUID();owner("insert into auth.users(id) values('"+actor+"');");
    mvc.perform(put("/api/v1/engagement/preferences").with(jwt().jwt(j->j.subject(actor.toString()))).contentType("application/json").content(analyticsPreferences(true))).andExpect(status().isOk());
    var held=new CountDownLatch(1);var release=new CountDownLatch(1);var executor=Executors.newSingleThreadExecutor();
    var lock=executor.submit(()->data.as(actor,db->{db.sql("select pg_advisory_xact_lock(hashtextextended(current_setting('castly.phase6.subject'),7316))").query().singleRow();held.countDown();try{if(!release.await(10,TimeUnit.SECONDS))throw new IllegalStateException("Fixture release timed out");}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IllegalStateException(e);}return null;}));
    try {
      assertTrue(held.await(5,TimeUnit.SECONDS));
      mvc.perform(put("/api/v1/engagement/preferences").with(jwt().jwt(j->j.subject(actor.toString()))).contentType("application/json").content(analyticsPreferences(false))).andExpect(status().isConflict());
      owner("do $$begin if not exists(select 1 from engagement_analytics.registrations where user_id='"+actor+"') or not(select analytics from public.engagement_preferences where user_id='"+actor+"') then raise exception 'Conflicting consent partially committed';end if;end$$;");
    } finally {release.countDown();lock.get(10,TimeUnit.SECONDS);executor.shutdownNow();}
    mvc.perform(put("/api/v1/engagement/preferences").with(jwt().jwt(j->j.subject(actor.toString()))).contentType("application/json").content(analyticsPreferences(false))).andExpect(status().isOk());
  }

  @Autowired com.castly.subscription.BillingProcessing billing;
  @Test void billingDirectoryAndDetailRequireFinanceAndBoundedFiltersWithoutProviderSecrets() throws Exception {
    UUID actor=UUID.fromString(u(2));String key=com.castly.subscription.GooglePlayService.hash(UUID.randomUUID().toString()),ref=com.castly.subscription.GooglePlayService.hash("Synthetic private provider token never returned");
    billing.execute(actor,"VERIFY",key,ref,ref,db->true);
    String finance=login(35),analyst=login(34),support=login(33);
    var listing=object(call("GET","/operations/billing?kind=VERIFY&state=SUCCEEDED&limit=1",35,finance,null).andExpect(status().isOk()));
    @SuppressWarnings("unchecked") var records=(List<Map<String,Object>>)listing.get("items");assertEquals(1,records.size());String id=records.getFirst().get("id").toString();
    String detail=call("GET","/operations/billing/"+id,35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.timeline.length()").value(2)).andReturn().getResponse().getContentAsString();
    assertFalse(detail.contains(ref));assertFalse(detail.contains("payload_digest"));assertFalse(detail.contains("subject_user"));assertFalse(detail.contains("Synthetic private provider token"));
    call("GET","/operations/billing",34,analyst,null).andExpect(status().isForbidden());call("GET","/operations/billing/"+id,33,support,null).andExpect(status().isForbidden());
    call("GET","/operations/billing?limit=51",35,finance,null).andExpect(status().isBadRequest());call("GET","/operations/billing?olderHours=-1",35,finance,null).andExpect(status().isBadRequest());
    call("GET","/operations/billing?state=FORGED",35,finance,null).andExpect(status().isBadRequest());call("GET","/operations/billing?beforeId="+id,35,finance,null).andExpect(status().isBadRequest());
    call("GET","/operations/billing?olderHours=24",35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    call("POST","/operations/billing/"+id+"/retry",35,finance,"{}").andExpect(status().isNotFound());
  }

  @Test void membershipProvenanceRequiresFinanceAndDoesNotTurnAccessIntoPaidEvidence() throws Exception {
    String finance=login(35),analyst=login(34),support=login(33),grant=UUID.randomUUID().toString();
    owner("insert into public.subscription_grants(id,user_id,entitlement,source,source_key,expires_at) values('"+grant+"','"+u(2)+"','creator_pro','google_play','google:'||repeat('f',64),now()+interval '1 year');");
    String response=call("GET","/operations/billing/memberships?classification=UNKNOWN",35,finance,null).andExpect(status().isOk())
      .andExpect(jsonPath("$.items[?(@.grant_id=='"+grant+"')].classification").value(org.hamcrest.Matchers.hasItem("UNKNOWN")))
      .andExpect(jsonPath("$.unavailable_classifications.length()").value(3)).andReturn().getResponse().getContentAsString();
    assertFalse(response.contains("user_id"));assertFalse(response.contains("provider_ref"));assertFalse(response.contains("source_key"));
    call("GET","/operations/billing/memberships",34,analyst,null).andExpect(status().isForbidden());call("GET","/operations/billing/memberships",33,support,null).andExpect(status().isForbidden());
    call("GET","/operations/billing/memberships?classification=FORGED",35,finance,null).andExpect(status().isBadRequest());
    call("GET","/operations/billing/memberships?limit=51",35,finance,null).andExpect(status().isBadRequest());
  }

  String billingOperation(UUID actor){String key=com.castly.subscription.GooglePlayService.hash(UUID.randomUUID().toString()),ref=com.castly.subscription.GooglePlayService.hash("Synthetic reconciliation source");billing.execute(actor,"VERIFY",key,ref,ref,db->true);return data.as(actor,db->{db.sql("select set_config('castly.billing.source','google',true)").query().singleRow();return db.sql("select id::text from billing_private.processing where request_key=:key").param("key",key).query(String.class).single();});}
  String billingChange(long version,String state,int assignee,UUID key,String note) throws Exception {var body=new LinkedHashMap<String,Object>();body.put("version",version);body.put("source_revision",2);body.put("status",state);body.put("assigned_to",assignee==0?null:u(assignee));body.put("priority","NORMAL");body.put("request_key",key);body.put("note",note);return json.writeValueAsString(body);}
  @Test void billingCasesReuseConfidentialNotesAndHistoryWithoutExpandingSupportOrTrustAccess() throws Exception {
    String finance=login(35),support=login(33),moderator=login(32),operation=billingOperation(UUID.fromString(u(2)));UUID key=UUID.randomUUID();
    String path="/operations/billing/"+operation+"/cases",input=json.writeValueAsString(Map.of("request_key",key,"priority","NORMAL","note","Synthetic finance-only reconciliation investigation"));
    @SuppressWarnings("unchecked") var created=(Map<String,Object>)object(call("POST",path,35,finance,input).andExpect(status().isOk())).get("record");String id=created.get("id").toString();
    call("POST",path,35,finance,input).andExpect(status().isOk()).andExpect(jsonPath("$.record.id").value(id));
    call("POST",path,35,finance,json.writeValueAsString(Map.of("request_key",key,"priority","NORMAL","note","Changed confidential intent must not replace the initial finding"))).andExpect(status().isConflict());
    call("POST",path,35,finance,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"priority","NORMAL","note","Another active source investigation would be a duplicate"))).andExpect(status().isConflict());
    String detail="/operations/billing/cases/"+id;
    call("GET",detail,35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.notes.length()").value(1)).andExpect(jsonPath("$.clock.first_response_applicable").value(false)).andExpect(jsonPath("$.clock.can_reply").value(false));
    call("GET",detail,33,support,null).andExpect(status().isForbidden());call("GET",detail,32,moderator,null).andExpect(status().isForbidden());
    call("GET","/operations/cases/"+id,33,support,null).andExpect(status().isNotFound());call("GET","/operations/cases/"+id+"/sla",33,support,null).andExpect(status().isNotFound());
    call("POST",path,35,finance,input,"aal2",400).andExpect(status().isForbidden());
    call("PATCH",detail,35,finance,billingChange(1,"ASSIGNED",33,UUID.randomUUID(),"An ordinary support agent cannot be assigned finance authority")).andExpect(status().isForbidden());
    call("GET",detail,35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.notes.length()").value(1)).andExpect(jsonPath("$.record.version").value(1));
    call("PATCH",detail,35,finance,billingChange(1,"ASSIGNED",35,UUID.randomUUID(),"Finance reviewer explicitly accepts this operational investigation")).andExpect(status().isOk());
    call("GET","/operations/billing/eligible-staff",35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.user_id=='"+u(35)+"')]").isNotEmpty());
    call("GET","/operations/billing/eligible-staff",33,support,null).andExpect(status().isForbidden());
    String manager=login(31);
    call("GET","/operations/cases",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.id=='"+id+"')]").isEmpty());
    call("GET","/operations/billing/"+operation+"/cases",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.id=='"+id+"')]").isNotEmpty());
    for(var step:List.of(Map.entry(2,"IN_PROGRESS"),Map.entry(3,"RESOLVED"),Map.entry(4,"CLOSED"),Map.entry(5,"IN_PROGRESS")))call("PATCH",detail,35,finance,billingChange(step.getKey(),step.getValue(),35,UUID.randomUUID(),"Synthetic coordination transition with no provider or entitlement action")).andExpect(status().isOk());
    call("GET",detail,35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.version").value(6)).andExpect(jsonPath("$.notes.length()").value(6));
    call("GET","/operations/billing/"+operation,35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.state").value("SUCCEEDED"));
  }
  @Test void billingCaseVersionConflictAndFinanceRevocationPreserveAuditAndIsolation() throws Exception {
    String manager=login(31),finance=login(35),operation=billingOperation(UUID.fromString(u(2)));String input=json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"priority","URGENT","note","Synthetic concurrency and authority revocation investigation"));
    @SuppressWarnings("unchecked") var created=(Map<String,Object>)object(call("POST","/operations/billing/"+operation+"/cases",35,finance,input).andExpect(status().isOk())).get("record");String id=created.get("id").toString(),path="/operations/billing/cases/"+id;
    String change=billingChange(1,"ASSIGNED",35,UUID.randomUUID(),"Concurrent assignment must have exactly one committed authority decision");var start=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
    try{var a=pool.submit(()->{start.await();return call("PATCH",path,31,manager,change).andReturn().getResponse().getStatus();});var b=pool.submit(()->{start.await();return call("PATCH",path,35,finance,change).andReturn().getResponse().getStatus();});start.countDown();var statuses=new ArrayList<>(List.of(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS)));Collections.sort(statuses);assertEquals(List.of(200,409),statuses);}finally{pool.shutdownNow();}
    call("GET",path,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.notes.length()").value(2));
    boolean revoked=false;
    try{
      call("PATCH","/principals/"+u(35),31,manager,change("SUPPORT_AGENT","active",1)).andExpect(status().isOk());revoked=true;
      call("GET",path,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.assigned_to").isEmpty()).andExpect(jsonPath("$.record.status").value("ESCALATED"));
      call("GET",path,35,finance,null).andExpect(status().isForbidden());
      call("GET","/operations/billing/eligible-staff",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$[?(@.user_id=='"+u(35)+"')]").isEmpty());
    }finally{if(revoked)call("PATCH","/principals/"+u(35),31,manager,change("FINANCE_ADMIN","active",2)).andExpect(status().isOk());}
  }

  @SuppressWarnings("unchecked") long unresolvedBilling(String session) throws Exception {var summary=(Map<String,Object>)object(call("GET","/operations/billing",35,session,null).andExpect(status().isOk())).get("issue_summary");return ((Number)summary.get("unresolved_total")).longValue();}
  void failedBilling(UUID actor,String key,String ref){assertThrows(org.springframework.web.server.ResponseStatusException.class,()->billing.execute(actor,"VERIFY",key,ref,ref,db->{throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE,"Synthetic provider failure; no actual transaction");}));}
  @Test void billingIssuesFenceResolutionAgainstLaterSourceOutcomesAndKeepFailureHistory() throws Exception {
    UUID actor=UUID.fromString(u(2));String finance=login(35),manager=login(31),key=com.castly.subscription.GooglePlayService.hash(UUID.randomUUID().toString()),ref=com.castly.subscription.GooglePlayService.hash("Synthetic review-version source");long baseline=unresolvedBilling(finance);
    failedBilling(actor,key,ref);
    String operation=data.as(actor,db->{db.sql("select set_config('castly.billing.source','google',true)").query().singleRow();return db.sql("select id::text from billing_private.processing where request_key=:key").param("key",key).query(String.class).single();});
    assertEquals(baseline+1,unresolvedBilling(finance));
    call("GET","/operations/billing/issues?state=RETRYABLE_FAILURE",35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.items[?(@.id=='"+operation+"')].review_state").value(org.hamcrest.Matchers.hasItem("NEEDS_TRIAGE")));
    @SuppressWarnings("unchecked") var created=(Map<String,Object>)object(call("POST","/operations/billing/"+operation+"/cases",35,finance,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"priority","NORMAL","note","Synthetic source failure investigation without payment authority"))).andExpect(status().isOk())).get("record");String id=created.get("id").toString(),path="/operations/billing/cases/"+id;
    call("PATCH",path,35,finance,billingChange(1,"ASSIGNED",35,UUID.randomUUID(),"An eligible finance reviewer accepts the source investigation")).andExpect(status().isOk());
    call("PATCH",path,35,finance,billingChange(2,"IN_PROGRESS",35,UUID.randomUUID(),"The reviewer investigates minimized source processing observations")).andExpect(status().isOk());
    failedBilling(actor,key,ref);
    call("PATCH",path,35,finance,billingChange(3,"RESOLVED",35,UUID.randomUUID(),"A stale source version must not acknowledge an unseen later failure")).andExpect(status().isConflict());
    call("GET",path,35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.source_revision").value(4)).andExpect(jsonPath("$.record.version").value(3)).andExpect(jsonPath("$.notes.length()").value(3));
    var body=json.readValue(billingChange(3,"RESOLVED",35,UUID.randomUUID(),"The current source outcome is reviewed as an administrative finding only"),new com.fasterxml.jackson.core.type.TypeReference<Map<String,Object>>(){});body.put("source_revision",4);
    call("PATCH",path,35,finance,json.writeValueAsString(body)).andExpect(status().isOk());assertEquals(baseline,unresolvedBilling(finance));
    call("GET","/operations/billing/"+operation,35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.state").value("RETRYABLE_FAILURE"));
    call("PATCH","/operations/cases/"+id,31,manager,json.writeValueAsString(Map.of("version",4,"status","CLOSED","assigned_to",u(35),"priority","NORMAL"))).andExpect(status().isForbidden());
    failedBilling(actor,key,ref);assertEquals(baseline+1,unresolvedBilling(finance));
    call("GET",path,35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.status").value("RESOLVED")).andExpect(jsonPath("$.source_revision").value(6));
    billing.execute(actor,"VERIFY",key,ref,ref,db->true);assertEquals(baseline,unresolvedBilling(finance));
    call("GET","/operations/billing/issues?limit=51",35,finance,null).andExpect(status().isBadRequest());
    call("GET","/operations/billing/issues?afterEpoch=0",35,finance,null).andExpect(status().isBadRequest());
    call("GET","/operations/billing/issues?kind=FORGED",35,finance,null).andExpect(status().isBadRequest());
  }
  @Test void financeNotesRemainRecentMfaScopedAndTuplePaginatedThroughEveryReadRoute() throws Exception {
    String finance=login(35),manager=login(31),operation=billingOperation(UUID.fromString(u(2)));
    @SuppressWarnings("unchecked") var created=(Map<String,Object>)object(call("POST","/operations/billing/"+operation+"/cases",35,finance,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"priority","NORMAL","note","Synthetic first confidential finance finding"))).andExpect(status().isOk())).get("record");String id=created.get("id").toString(),path="/operations/billing/cases/"+id;
    call("PATCH",path,35,finance,billingChange(1,"ASSIGNED",35,UUID.randomUUID(),"Synthetic second confidential finance finding")).andExpect(status().isOk());
    var first=object(call("GET",path+"/notes?limit=1",35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.has_more").value(true)));
    @SuppressWarnings("unchecked") var firstItems=(List<Map<String,Object>>)first.get("items");
    String cursor="?limit=1&before_at="+first.get("next_before_at").toString()+"&before_id="+first.get("next_before_id");
    var second=object(call("GET",path+"/notes"+cursor,35,finance,null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.has_more").value(false)));
    @SuppressWarnings("unchecked") var secondItems=(List<Map<String,Object>>)second.get("items");assertNotEquals(firstItems.getFirst().get("id"),secondItems.getFirst().get("id"));
    call("GET",path,35,finance,null,"aal2",400).andExpect(status().isForbidden());call("GET",path+"/notes",35,finance,null,"aal2",400).andExpect(status().isForbidden());
    call("GET","/operations/cases/"+id,31,manager,null,"aal2",400).andExpect(status().isOk()).andExpect(jsonPath("$.notes.length()").value(0));
    call("GET",path+"/notes?limit=26",35,finance,null).andExpect(status().isBadRequest());
  }

  @Test void financeFindingPagesEnforceAByteBudgetWithoutLosingUnicodeHistory() throws Exception {
    String finance=login(35),operation=billingOperation(UUID.fromString(u(2)));
    @SuppressWarnings("unchecked") var created=(Map<String,Object>)object(call("POST","/operations/billing/"+operation+"/cases",35,finance,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"priority","NORMAL","note","Synthetic initial Unicode budget finding"))).andExpect(status().isOk())).get("record");String id=created.get("id").toString(),path="/operations/billing/cases/"+id;
    for(int i=1;i<=11;i++)call("PATCH",path,35,finance,billingChange(i,"OPEN",0,UUID.randomUUID(),"Synthetic "+i+" "+"अ".repeat(3950))).andExpect(status().isOk());
    String cursor="";var seen=new HashSet<String>();int pages=0;
    do{
      var response=call("GET",path+"/notes"+cursor,35,finance,null).andExpect(status().isOk());assertTrue(response.andReturn().getResponse().getContentAsByteArray().length<125000);
      var data=object(response);@SuppressWarnings("unchecked") var notes=(List<Map<String,Object>>)data.get("items");assertFalse(notes.isEmpty());
      for(var note:notes)assertTrue(seen.add(note.get("id").toString()),"Tuple cursor cannot duplicate findings");pages++;
      if(!Boolean.TRUE.equals(data.get("has_more")))break;
      cursor="?before_at="+data.get("next_before_at")+"&before_id="+data.get("next_before_id");assertTrue(pages<5,"Bounded fixture should complete in at most four pages");
    }while(true);
    assertEquals(12,seen.size());assertTrue(pages>1,"Byte budget must split long Unicode findings");
  }

  @Test void bookingOversightFiltersOnlyRecordedCodesAndNeverCopiesPrivateExplanations() throws Exception {
    String manager=login(31),booking=UUID.randomUUID().toString(),other=UUID.randomUUID().toString();
    owner("insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) values('"+u(2)+"','Synthetic oversight talent','actors','Public Pune',1000,'Synthetic',true) on conflict(id) do update set published=true;insert into public.bookings(id,client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget) values('"+booking+"','"+u(1)+"','"+u(2)+"','Synthetic oversight',current_date+2,'Private address','Private requirements',1000),('"+other+"','"+u(1)+"','"+u(2)+"','Other synthetic oversight',current_date+2,'Other private address','Other private requirements',1000);");
    mvc.perform(post("/api/v1/bookings/"+booking+"/cancel").with(jwt().jwt(j->j.subject(u(1)))).contentType("application/json").content("{\"code\":\"SAFETY_CONCERN\",\"explanation\":\"Private allegation never disclose in oversight\"}")).andExpect(status().isOk());
    mvc.perform(post("/api/v1/bookings/"+other+"/cancel").with(jwt().jwt(j->j.subject(u(1))))).andExpect(status().isOk());
    String list=call("GET","/operations/directory/booking?reference="+booking+"&cancellationCode=SAFETY_CONCERN",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1)).andExpect(jsonPath("$.items[0].cancellation_code").value("SAFETY_CONCERN")).andReturn().getResponse().getContentAsString();
    String detail=call("GET","/operations/directory/booking/"+booking,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.cancellation[0].code").value("SAFETY_CONCERN")).andReturn().getResponse().getContentAsString();
    assertFalse(list.contains("Private allegation"));assertFalse(detail.contains("Private allegation"));assertFalse(detail.contains("Private address"));
    call("GET","/operations/directory/booking?reference="+other+"&cancellationCode=NOT_SPECIFIED",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(1));
    call("GET","/operations/directory/booking?reference="+booking+"&cancellationCode=NOT_SPECIFIED",31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.items.length()").value(0));
    call("GET","/operations/directory/booking?cancellationCode=INVENTED",31,manager,null).andExpect(status().isBadRequest());
    call("GET","/operations/directory/dispute?cancellationCode=SAFETY_CONCERN",31,manager,null).andExpect(status().isBadRequest());
    call("GET","/operations/directory/booking/"+booking,34,login(34),null).andExpect(status().isForbidden());
  }

  @Test void bookingRestrictionObservationRequiresSeparatePermissionAndNeverOverridesBooking() throws Exception {
    String manager=login(31),operations=login(36),booking=UUID.randomUUID().toString();
    owner("insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) values('"+u(2)+"','Synthetic restricted talent','actors','Pune',1000,'Synthetic',true) on conflict(id) do update set published=true;insert into public.bookings(id,client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget,status) values('"+booking+"','"+u(1)+"','"+u(2)+"','Synthetic restriction oversight',current_date+2,'Private address','Private requirements',1000,'accepted');");
    accountCommand(31,manager,2,"ENFORCE",enforcementPayload(0,"TEMPORARILY_SUSPENDED",1)).andExpect(status().isOk());
    String path="/operations/directory/booking/"+booking;
    String visible=call("GET",path,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.status").value("accepted")).andExpect(jsonPath("$.participant_restrictions_available").value(true)).andExpect(jsonPath("$.participant_restrictions[1].participant").value("TALENT")).andExpect(jsonPath("$.participant_restrictions[1].state").value("TEMPORARILY_SUSPENDED")).andReturn().getResponse().getContentAsString();
    for(String hidden:List.of("Protective account security hold","Confidential local investigation","evidence_ref","denied"))assertFalse(visible.contains(hidden));
    owner("delete from admin_private.role_permissions where role='OPERATIONS_ADMIN' and permission='accounts.read';");
    try {
      call("GET",path,36,operations,null).andExpect(status().isOk()).andExpect(jsonPath("$.participant_restrictions_available").value(false)).andExpect(jsonPath("$.participant_restrictions.length()").value(0)).andExpect(jsonPath("$.record.status").value("accepted"));
    } finally {owner("insert into admin_private.role_permissions(role,permission) values('OPERATIONS_ADMIN','accounts.read') on conflict do nothing;");}
    owner("update enforcement_private.accounts set until_at=clock_timestamp()-interval '1 second' where user_id='"+u(2)+"';");
    call("GET",path,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.participant_restrictions[1].participant").value("TALENT")).andExpect(jsonPath("$.participant_restrictions[1].state").value("ACTIVE")).andExpect(jsonPath("$.record.status").value("accepted"));
  }

  @Test void bookingRelatedCaseEscalationRemainsScopedAndDoesNotChangeSourceOutcome() throws Exception {
    String manager=login(31),booking=UUID.randomUUID().toString();
    owner("insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) values('"+u(2)+"','Synthetic linked talent','actors','Pune',1000,'Synthetic',true) on conflict(id) do update set published=true;insert into public.bookings(id,client_id,talent_id,project_type,proposed_date,location,requirements,indicative_budget) values('"+booking+"','"+u(1)+"','"+u(2)+"','Synthetic linked cases',current_date+2,'Private address','Private requirements',1000);");
    String support=object(call("POST","/operations/cases",31,manager,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"category","booking","resource_id",booking,"priority","HIGH"))).andExpect(status().isOk())).get("id").toString();
    call("PATCH","/operations/cases/"+support,31,manager,json.writeValueAsString(Map.of("version",1,"status","ESCALATED","assigned_to",u(33),"priority","HIGH"))).andExpect(status().isOk());
    String path="/operations/directory/booking/"+booking;
    call("GET",path,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.record.status").value("requested")).andExpect(jsonPath("$.cases.length()").value(1)).andExpect(jsonPath("$.cases[0].id").value(support)).andExpect(jsonPath("$.cases[0].status").value("ESCALATED")).andExpect(jsonPath("$.cases_have_more").value(false));
    owner("delete from admin_private.role_permissions where role='OPERATIONS_ADMIN' and permission='support.read';");
    try {call("GET",path,36,login(36),null).andExpect(status().isOk()).andExpect(jsonPath("$.cases.length()").value(0));}
    finally {owner("insert into admin_private.role_permissions(role,permission) values('OPERATIONS_ADMIN','support.read') on conflict do nothing;");}
  }

  void executiveInventoryFixture(String prefix) throws Exception {
    owner("insert into auth.users(id) select ('"+prefix+"00000-0000-0000-0000-'||lpad(i::text,12,'0'))::uuid from generate_series(1,5)i;update public.users set primary_role='talent' where id::text like '"+prefix+"00000-%';insert into public.talent_profiles(id,display_name,category_id,city,day_rate,bio,published) select id,'Synthetic executive talent','actors','Public Pune',1000,'Synthetic reviewed facts',true from public.users where id::text like '"+prefix+"00000-%';insert into public.verification_requests(user_id,status,statement,consent_version,expires_at) select id,'VERIFIED','Synthetic verified inventory statement','verification-v1',now()+interval '2 days' from public.users where id::text like '"+prefix+"00000-%';insert into public.creator_verification_badges(user_id,verified_until,portfolio_reviewed,profile_facts) select id,now()+interval '1 day',true,trust_private.review_facts(t) from public.talent_profiles t where id::text like '"+prefix+"00000-%';insert into public.subscription_grants(user_id,entitlement,source,source_key,starts_at,expires_at) select u.id,'creator_pro','legacy','inventory:'||u.id||':'||i,now()-interval '1 day',now()+interval '2 days' from public.users u cross join generate_series(1,2)i where u.id::text like '"+prefix+"00000-%';");
  }
  @SuppressWarnings("unchecked") Map<String,Object> inventoryMetric(Map<String,Object> report,String name){
    var inventory=(Map<String,Object>)report.get("executive_inventory");return ((List<Map<String,Object>>)inventory.get("metrics")).stream().filter(m->m.get("metric").equals(name)).findFirst().orElseThrow();
  }
  void assertInventoryMatchesSource(Map<String,Object> metric,String sourceQuery) throws Exception {
    Object value=metric.get("value");String literal=value==null?"null":((Number)value).toString();
    owner("do $$declare expected bigint;actual bigint:="+literal+";begin select count(*) into expected from ("+sourceQuery+") facts;if (expected>=5 and actual is distinct from expected) or(expected<5 and actual is not null) then raise exception 'Executive inventory differs from independent source facts';end if;end$$;");
    if(value==null)assertEquals("SUPPRESSED",metric.get("status"));else assertEquals("AVAILABLE",metric.get("status"));
  }
  static final String EFFECTIVE_VERIFIED_SOURCE="select t.id from public.talent_profiles t join public.creator_verification_badges b on b.user_id=t.id join public.verification_requests v on v.user_id=t.id where v.status='VERIFIED' and v.expires_at>statement_timestamp() and b.verified_until>statement_timestamp() and b.portfolio_reviewed and b.profile_facts=trust_private.review_facts(t)";
  static final String ACTIVE_ACCESS_SOURCE="select distinct user_id from public.subscription_grants where entitlement='creator_pro' and starts_at<=statement_timestamp() and(expires_at is null or expires_at>statement_timestamp()) and revoked_at is null";

  @Test void executiveInventoryDistinguishesEffectiveVerificationDistinctAccessAndMissingPaidSources() throws Exception {
    executiveInventoryFixture("768");String manager=login(31),analyst=login(34),day=LocalDate.now(ZoneOffset.UTC).toString();
    String route="/analytics/executive?from="+day+"&until="+day;
    var report=object(call("GET",route,31,manager,null).andExpect(status().isOk()).andExpect(jsonPath("$.executive_inventory.metrics.length()").value(13)).andExpect(jsonPath("$.previous_period.until").value(LocalDate.now(ZoneOffset.UTC).minusDays(1).toString())).andExpect(jsonPath("$.registration_retention.scope").exists()));
    assertInventoryMatchesSource(inventoryMetric(report,"effectively_verified_talent"),EFFECTIVE_VERIFIED_SOURCE);
    assertInventoryMatchesSource(inventoryMetric(report,"active_creator_access"),ACTIVE_ACCESS_SOURCE);
    assertInventoryMatchesSource(inventoryMetric(report,"published_talent"),"select id from public.talent_profiles where published");
    assertInventoryMatchesSource(inventoryMetric(report,"accounts.talent"),"select id from public.users where primary_role='talent'");
    if(List.of("accounts.client","accounts.talent","accounts.unselected").stream().anyMatch(key->"SUPPRESSED".equals(inventoryMetric(report,key).get("status")))){assertEquals("SUPPRESSED",inventoryMetric(report,"accounts.total").get("status"));assertNull(inventoryMetric(report,"accounts.total").get("value"));}
    for(String unsupported:List.of("verified_paying_subscribers","complimentary_memberships","trial_memberships")){var metric=inventoryMetric(report,unsupported);assertEquals("UNAVAILABLE",metric.get("status"));assertNull(metric.get("value"));}
    var restricted=object(call("GET",route,34,analyst,null).andExpect(status().isOk()));
    var access=inventoryMetric(restricted,"active_creator_access");assertEquals("NOT_AUTHORIZED",access.get("status"));assertNull(access.get("value"));assertInventoryMatchesSource(inventoryMetric(restricted,"effectively_verified_talent"),EFFECTIVE_VERIFIED_SOURCE);
    String minimized=json.writeValueAsString(report.get("executive_inventory"));for(String hidden:List.of("76800000-","source_fingerprint","provider_ref","facts_digest","purchase_token"))assertFalse(minimized.contains(hidden));
    call("GET",route,33,login(33),null).andExpect(status().isForbidden());
  }

  @Test void executiveInventorySerializesConcurrentSourceChangesAndRollsBackWithItsSource() throws Exception {
    executiveInventoryFixture("769");String manager=login(31),day=LocalDate.now(ZoneOffset.UTC).toString(),route="/analytics/growth?from="+day+"&until="+day;
    var before=object(call("GET",route,31,manager,null).andExpect(status().isOk()));
    assertThrows(IllegalStateException.class,()->data.as(UUID.fromString("76900000-0000-0000-0000-000000000001"),db->{db.sql("update public.talent_profiles set bio='Synthetic rolled-back invalidation' where id=private.request_user_id()").update();throw new IllegalStateException("Synthetic rollback");}));
    var rollback=object(call("GET",route,31,manager,null).andExpect(status().isOk()));assertEquals(inventoryMetric(before,"effectively_verified_talent").get("value"),inventoryMetric(rollback,"effectively_verified_talent").get("value"));
    var ready=new CountDownLatch(5);var start=new CountDownLatch(1);
    try(var executor=Executors.newVirtualThreadPerTaskExecutor()){
      var tasks=new ArrayList<Future<?>>();for(int n=1;n<=5;n++){UUID actor=UUID.fromString("76900000-0000-0000-0000-"+String.format("%012d",n));tasks.add(executor.submit(()->{ready.countDown();assertTrue(start.await(10,TimeUnit.SECONDS));data.as(actor,db->{assertEquals(1,db.sql("update public.talent_profiles set bio='Synthetic concurrent facts invalidation' where id=private.request_user_id()").update());return null;});return null;}));}
      assertTrue(ready.await(10,TimeUnit.SECONDS));start.countDown();for(var task:tasks)task.get(30,TimeUnit.SECONDS);
    }
    var after=object(call("GET",route,31,manager,null).andExpect(status().isOk()));assertInventoryMatchesSource(inventoryMetric(after,"effectively_verified_talent"),EFFECTIVE_VERIFIED_SOURCE);assertInventoryMatchesSource(inventoryMetric(after,"active_creator_access"),ACTIVE_ACCESS_SOURCE);
    assertThrows(org.springframework.dao.DataAccessException.class,()->data.as(UUID.fromString("76900000-0000-0000-0000-000000000001"),db->db.sql("select inventory_private.current_count('accounts.total',statement_timestamp())").query(Long.class).single()));
    assertEquals(0,data.as(UUID.fromString(u(31)),db->db.sql("select count(*) from inventory_private.points").query(Integer.class).single()).intValue());
  }

  long timingPolicy(String session) throws Exception {
    var current=object(call("GET","/operations/support-policy",31,session,null).andExpect(status().isOk()));var input=new LinkedHashMap<String,Object>();
    for(String name:List.of("version","first_response_seconds","resolution_seconds","routine_days","investigation_days","evidence_days","analytics_months","export_hours","audit_years"))input.put(name,current.get(name));
    input.put("reason","Synthetic isolated timing cohort; identical approved target values");return ((Number)object(call("POST","/operations/support-policy",31,session,json.writeValueAsString(input)).andExpect(status().isOk())).get("version")).longValue();
  }
  @SuppressWarnings("unchecked") Map<String,Object> timingRow(Map<String,Object> report,String kind,String state,long policy){
    var timing=(Map<String,Object>)report.get("lifecycle_timing");return ((List<Map<String,Object>>)timing.get("rows")).stream().filter(row->row.get("kind").equals(kind)&&row.get("state").equals(state)&&((Number)row.get("policy_version")).longValue()==policy).findFirst().orElseThrow();
  }
  @SuppressWarnings("unchecked") @Test void lifecycleSupportMeansUseRealRepliesAndPausedCompletedClocksWithoutPrivateContent() throws Exception {
    String manager=login(31),operations=login(36),support=login(33);long policy=timingPolicy(manager);var ids=new ArrayList<String>();
    for(int n=0;n<5;n++){
      int actor=n<3?31:36;String session=n<3?manager:operations;
      String id=object(call("POST","/operations/cases",actor,session,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"category","user","resource_id",u(2),"priority","NORMAL"))).andExpect(status().isOk())).get("id").toString();ids.add(id);
      int version=1;call("PATCH","/operations/cases/"+id,actor,session,json.writeValueAsString(Map.of("version",version++,"status","ASSIGNED","assigned_to",u(33),"priority","NORMAL"))).andExpect(status().isOk());
      call("PATCH","/operations/cases/"+id,actor,session,json.writeValueAsString(Map.of("version",version++,"status","IN_PROGRESS","assigned_to",u(33),"priority","NORMAL"))).andExpect(status().isOk());
      call("POST","/operations/cases/"+id+"/messages",33,support,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"body","Private human support reply must never be in analytics","information_request",n==0))).andExpect(status().isOk());
      if(n==0){
        call("PATCH","/operations/cases/"+id,actor,session,json.writeValueAsString(Map.of("version",version++,"status","WAITING_FOR_USER","assigned_to",u(33),"priority","NORMAL"))).andExpect(status().isOk());
        ownerSupport("POST","/cases/"+id+"/messages",2,json.writeValueAsString(Map.of("request_key",UUID.randomUUID(),"body","Private requested owner information"))).andExpect(status().isOk());
        call("PATCH","/operations/cases/"+id,actor,session,json.writeValueAsString(Map.of("version",version++,"status","IN_PROGRESS","assigned_to",u(33),"priority","NORMAL"))).andExpect(status().isOk());
      }
      for(String state:List.of("RESOLVED","CLOSED"))call("PATCH","/operations/cases/"+id,actor,session,json.writeValueAsString(Map.of("version",version++,"status",state,"assigned_to",u(33),"priority","NORMAL"))).andExpect(status().isOk());
    }
    String day=LocalDate.now(ZoneOffset.UTC).toString(),route="/analytics/trust?from="+day+"&until="+day;
    var report=object(call("GET",route,31,manager,null).andExpect(status().isOk()));var row=timingRow(report,"support","CLOSED",policy);var metrics=(Map<String,Map<String,Object>>)row.get("metrics");
    assertEquals(5,((Number)metrics.get("resolution_samples").get("value")).intValue());assertEquals("AVAILABLE",metrics.get("mean_resolution_seconds").get("status"));assertEquals("AVAILABLE",metrics.get("mean_first_seconds").get("status"));
    String actual=metrics.get("mean_resolution_seconds").get("value").toString();
    owner("do $$declare expected numeric;begin select avg(extract(epoch from(resolved_at-started_at))-paused_seconds) into expected from support_private.case_clock where policy_version="+policy+" and status='CLOSED';if abs(expected-"+actual+"::numeric)>0.000050001 then raise exception 'Mean is not the weighted actual active-resolution source value';end if;if not exists(select 1 from support_private.case_clock where policy_version="+policy+" and paused_seconds>0) then raise exception 'Genuine owner information request did not record a pause';end if;end$$;");
    String minimized=json.writeValueAsString(report.get("lifecycle_timing"));for(String id:ids)assertFalse(minimized.contains(id));assertFalse(minimized.contains("Private human support"));assertFalse(minimized.contains("Private requested owner"));
    call("GET",route,34,login(34),null).andExpect(status().isOk());call("GET",route,33,support,null).andExpect(status().isForbidden());call("GET",route,35,login(35),null).andExpect(status().isForbidden());
  }

}
