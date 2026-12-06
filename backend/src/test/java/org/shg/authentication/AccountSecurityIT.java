package org.shg.authentication;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.shg.authentication.service.LoginRateLimiter;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.shared.error.ApiException;
import org.shg.users.service.BootstrapAccountService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"shg.security.login-account-limit=1000", "shg.security.login-address-limit=10000", "shg.security.reset-key-limit=1000", "shg.security.reset-address-limit=10000"})
@AutoConfigureMockMvc
@Testcontainers
class AccountSecurityIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");
    private static final String ROOT = "root-admin";
    private static final String TEMPORARY = "Temporary-Password-2026";
    private static final String PASSWORD = "Changed-Password-2026";
    private static final String ROOT_ROLE = "00000000-0000-0000-0000-000000000001";
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @Autowired org.springframework.context.ApplicationContext context;
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired BootstrapAccountService bootstrap;
    @Autowired AdministrationGuard guard;
    @Autowired PlatformTransactionManager transactions;
    private final JsonMapper json = JsonMapper.builder().build();
    private MockHttpSession root;

    @BeforeEach void administrator() throws Exception {
        if (Integer.valueOf(0).equals(jdbc.queryForObject("SELECT count(*) FROM users", Integer.class))) {
            bootstrap.initialize(ROOT, TEMPORARY, Set.of(Permission.GROUP_VIEW, Permission.LOAN_VIEW, Permission.PASSWORD_RESET_ISSUE));
            var first = login(ROOT, TEMPORARY);
            mutate(post("/api/v1/auth/password-changes"), first,
                    Map.of("currentPassword", TEMPORARY, "newPassword", PASSWORD), 204);
        }
        root = login(ROOT, PASSWORD);
    }

    @Test void currentCapabilitiesArePrivateAndNeverIncludeOtherUsersGrants() throws Exception {
        mvc.perform(get("/api/v1/auth/capabilities").secure(true)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/auth/capabilities").secure(true).session(root))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.grants[?(@.permission == 'ROLE_MANAGE')].scopeKind").value(org.hamcrest.Matchers.hasItem("ORGANIZATION")))
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
        String login = "caps-" + UUID.randomUUID(); createUser(login);
        var ordinary = readyUser(login);
        mvc.perform(get("/api/v1/auth/capabilities").secure(true).session(ordinary))
                .andExpect(status().isOk()).andExpect(jsonPath("$.grants").isEmpty());
    }

    @Test void currentCapabilitiesFilterFutureExpiredDisabledAndRevokedAssignments() throws Exception {
        String login = "caps-" + UUID.randomUUID(); UUID user = createUser(login); readyUser(login);
        UUID role = createRole();
        mutate(put("/api/v1/roles/" + role + "/permissions"), root,
                Map.of("permissions", Set.of("GROUP_VIEW"), "expectedVersion", 0, "reason", "Navigation scope test"), 200);
        var grant = mutate(post("/api/v1/users/" + user + "/role-assignments"), root,
                Map.of("roleId", role, "scopeKind", "ORGANIZATION", "reason", "Navigation scope test"), 201);
        UUID assignment = UUID.fromString(field(grant, "$.id"));
        var session = login(login, PASSWORD);
        mvc.perform(get("/api/v1/auth/capabilities").secure(true).session(session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.grants.length()").value(1))
                .andExpect(jsonPath("$.grants[0].permission").value("GROUP_VIEW"));
        jdbc.update("UPDATE roles SET enabled=false WHERE id=?", role);
        mvc.perform(get("/api/v1/auth/capabilities").secure(true).session(session)).andExpect(jsonPath("$.grants").isEmpty());
        jdbc.update("UPDATE roles SET enabled=true WHERE id=?", role);
        jdbc.update("UPDATE user_roles SET valid_from=CURRENT_TIMESTAMP+INTERVAL '1 day' WHERE id=?", assignment);
        mvc.perform(get("/api/v1/auth/capabilities").secure(true).session(session)).andExpect(jsonPath("$.grants").isEmpty());
        jdbc.update("UPDATE user_roles SET valid_from=CURRENT_TIMESTAMP-INTERVAL '2 days', valid_to=CURRENT_TIMESTAMP-INTERVAL '1 day' WHERE id=?", assignment);
        mvc.perform(get("/api/v1/auth/capabilities").secure(true).session(session)).andExpect(jsonPath("$.grants").isEmpty());
        jdbc.update("UPDATE user_roles SET valid_to=NULL, revoked_at=CURRENT_TIMESTAMP WHERE id=?", assignment);
        mvc.perform(get("/api/v1/auth/capabilities").secure(true).session(session)).andExpect(jsonPath("$.grants").isEmpty());
    }

    @Test void csrfProtectsLoginAndCredentialsAreNotEnumerated() throws Exception {
        mvc.perform(post("/api/v1/auth/login").secure(true).contentType("application/json")
                .content(json.writeValueAsString(Map.of("login", ROOT, "password", PASSWORD))))
                .andExpect(status().isForbidden());
        var anonymous = new MockHttpSession();
        var unknown = mutate(post("/api/v1/auth/login"), anonymous,
                Map.of("login", "missing-" + UUID.randomUUID(), "password", PASSWORD), 401);
        var wrong = mutate(post("/api/v1/auth/login"), new MockHttpSession(),
                Map.of("login", ROOT, "password", "Incorrect-Password-2026"), 401);
        assertEquals("AUTHENTICATION_FAILED", field(unknown, "$.code"));
        assertEquals(field(unknown, "$.detail"), field(wrong, "$.detail"));
        assertFalse(wrong.getResponse().getContentAsString().contains("Incorrect-Password"));
    }

    @Test void loginRotatesSessionAndInvalidatesThePreLoginCsrfToken() throws Exception {
        var session = new MockHttpSession();
        String beforeId = session.getId();
        String oldToken = csrf(session);
        mvc.perform(post("/api/v1/auth/login").secure(true).session(session).with(validSession(session)).header("X-CSRF-TOKEN", oldToken)
                .contentType("application/json").content(json.writeValueAsString(Map.of("login", ROOT, "password", PASSWORD))))
                .andExpect(status().isOk());
        assertNotEquals(beforeId, session.getId());
        mvc.perform(get("/api/v1/auth/me").secure(true).session(session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.login").value(ROOT)).andExpect(jsonPath("$.passwordHash").doesNotExist());
        mvc.perform(post("/api/v1/users").secure(true).session(session).header("X-CSRF-TOKEN", oldToken)
                .contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        assertFalse(session.getAttribute("SPRING_SECURITY_CONTEXT").toString().contains("{bcrypt}"));
    }

    @Test void logoutInvalidatesSessionAndUnknownBusinessRoutesStayClosed() throws Exception {
        mvc.perform(get("/api/v1/repayments").secure(true).session(root)).andExpect(status().isForbidden());
        mutate(post("/api/v1/auth/logout"), root, Map.of(), 204);
        assertTrue(root.isInvalid());
        mvc.perform(get("/api/v1/auth/me").secure(true)).andExpect(status().isUnauthorized());
    }

    @Test void temporaryPasswordRequiresChangeAndChangeRevokesSessions() throws Exception {
        String login = "user-" + UUID.randomUUID();
        createUser(login);
        var temporary = login(login, TEMPORARY);
        mvc.perform(get("/api/v1/users").secure(true).session(temporary))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("PASSWORD_CHANGE_REQUIRED"));
        mutate(post("/api/v1/auth/password-changes"), temporary,
                Map.of("currentPassword", TEMPORARY, "newPassword", PASSWORD), 204);
        assertTrue(temporary.isInvalid());
        var changed = login(login, PASSWORD);
        mvc.perform(get("/api/v1/auth/me").secure(true).session(changed))
                .andExpect(status().isOk()).andExpect(jsonPath("$.passwordChangeRequired").value(false));
        mutate(post("/api/v1/auth/login"), new MockHttpSession(), Map.of("login", login, "password", TEMPORARY), 401);
    }

    @Test void accountDeactivationRevokesAnExistingSession() throws Exception {
        String login = "user-" + UUID.randomUUID();
        UUID id = createUser(login);
        var session = login(login, TEMPORARY);
        mutate(post("/api/v1/users/" + id + "/deactivation"), root,
                Map.of("expectedVersion", version(id), "reason", "Suspend account"), 200);
        mvc.perform(get("/api/v1/auth/me").secure(true).session(session)).andExpect(status().isUnauthorized());
        mutate(post("/api/v1/auth/login"), new MockHttpSession(), Map.of("login", login, "password", TEMPORARY), 401);
    }

    @Test void cannotSelfElevateOrDelegatePermissionsAboveTheCeiling() throws Exception {
        UUID id = rootId();
        mutate(post("/api/v1/users/" + id + "/deactivation"), root,
                Map.of("expectedVersion", version(id), "reason", "Attempt self-deactivation"), 403);
        mutate(put("/api/v1/roles/" + ROOT_ROLE + "/permissions"), root,
                Map.of("permissions", Set.of("ROLE_MANAGE"), "expectedVersion", 0, "reason", "Attempt self-change"), 403);
        UUID role = createRole();
        mutate(put("/api/v1/roles/" + role + "/permissions"), root,
                Map.of("permissions", Set.of("REPAYMENT_APPROVE"), "expectedVersion", 0, "reason", "Exceeds ceiling"), 403);
        mutate(post("/api/v1/users/" + id + "/role-assignments"), root,
                Map.of("roleId", role, "scopeKind", "ORGANIZATION", "reason", "Self grant"), 403);
    }

    @Test void ordinaryUserCannotUseAdministrationApis() throws Exception {
        String login = "user-" + UUID.randomUUID();
        createUser(login);
        var session = readyUser(login);
        mvc.perform(get("/api/v1/users").secure(true).session(session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/roles").secure(true).session(session)).andExpect(status().isForbidden());
        mutate(post("/api/v1/roles"), session,
                Map.of("code", "FORBIDDEN", "name", "Forbidden", "reason", "Attempt"), 403);
    }

    @Test void roleAssignmentAndRevocationInvalidateRecipientSessions() throws Exception {
        String login = "user-" + UUID.randomUUID();
        UUID user = createUser(login);
        var session = readyUser(login);
        UUID role = createRole();
        mutate(put("/api/v1/roles/" + role + "/permissions"), root,
                Map.of("permissions", Set.of("GROUP_VIEW"), "expectedVersion", 0, "reason", "Read-only role"), 200);
        var assigned = mutate(post("/api/v1/users/" + user + "/role-assignments"), root,
                Map.of("roleId", role, "scopeKind", "ORGANIZATION", "reason", "Organization read access"), 201);
        mvc.perform(get("/api/v1/users/" + user + "/role-assignments").secure(true).session(root))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].scopes[0].scopeKind").value("ORGANIZATION"));
        mvc.perform(get("/api/v1/auth/me").secure(true).session(session)).andExpect(status().isUnauthorized());
        var current = login(login, PASSWORD);
        String assignment = field(assigned, "$.id");
        mutate(post("/api/v1/users/" + user + "/role-assignments/" + assignment + "/revocation"), root,
                Map.of("reason", "End access"), 204);
        mvc.perform(get("/api/v1/auth/me").secure(true).session(current)).andExpect(status().isUnauthorized());
        assertNotNull(jdbc.queryForObject("SELECT revoked_at FROM user_roles WHERE id = ?", java.sql.Timestamp.class, UUID.fromString(assignment)));
    }

    @Test void absoluteSessionExpiryDoesNotSlideWithActivity() throws Exception {
        root.setAttribute("SHG_AUTHENTICATED_AT", Instant.now().minusSeconds(8 * 3600));
        mvc.perform(get("/api/v1/auth/me").secure(true).session(root)).andExpect(status().isUnauthorized());
    }

    @Test void bootstrapCannotRunAgainAndNeverStoresPlaintextPasswords() {
        assertThrows(ApiException.class, () -> bootstrap.initialize("second-admin", TEMPORARY, Set.of()));
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE login_normalized = ?", String.class, ROOT);
        assertNotNull(hash);
        assertTrue(hash.startsWith("{bcrypt}"));
        assertFalse(hash.contains(PASSWORD));
    }

    @Test void lastAdministratorProtectionRollsBackRemoval() {
        var transaction = new TransactionTemplate(transactions);
        assertThrows(ApiException.class, () -> transaction.execute(status -> {
            jdbc.update("DELETE FROM role_permissions WHERE role_id = ? AND permission_code = 'ROLE_MANAGE'", UUID.fromString(ROOT_ROLE));
            guard.protectLastAdministrator();
            return null;
        }));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM role_permissions WHERE role_id = ? AND permission_code = 'ROLE_MANAGE'",
                Integer.class, UUID.fromString(ROOT_ROLE)));
    }

    @Test void auditFailureRollsBackPermissionMutation() throws Exception {
        UUID role = createRole();
        jdbc.execute("""
                CREATE FUNCTION test_reject_role_audit() RETURNS trigger LANGUAGE plpgsql AS $$
                BEGIN IF NEW.action = 'ROLE_PERMISSIONS_CHANGED' THEN RAISE EXCEPTION 'injected audit failure'; END IF; RETURN NEW; END; $$
                """);
        jdbc.execute("CREATE TRIGGER test_role_audit BEFORE INSERT ON audit_logs FOR EACH ROW EXECUTE FUNCTION test_reject_role_audit()");
        try {
            mutate(put("/api/v1/roles/" + role + "/permissions"), root,
                    Map.of("permissions", Set.of("GROUP_VIEW"), "expectedVersion", 0, "reason", "Rollback test"), 500);
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM role_permissions WHERE role_id = ?", Integer.class, role));
            assertEquals(0L, jdbc.queryForObject("SELECT version FROM roles WHERE id = ?", Long.class, role));
        } finally {
            jdbc.execute("DROP TRIGGER test_role_audit ON audit_logs");
            jdbc.execute("DROP FUNCTION test_reject_role_audit()");
        }
    }

    @Test void databaseRateLimitNormalizesAccountsAndExpires() {
        String login = "rate-" + UUID.randomUUID();
        Instant now = Instant.now();
        var limiter = new LoginRateLimiter(jdbc, Clock.fixed(now, ZoneOffset.UTC), 2, 10);
        assertTrue(limiter.allow(login, "test-address"));
        assertTrue(limiter.allow(login.toUpperCase(java.util.Locale.ROOT), "test-address"));
        assertFalse(limiter.allow(login, "test-address"));
        var later = new LoginRateLimiter(jdbc, Clock.fixed(now.plusSeconds(301), ZoneOffset.UTC), 2, 10);
        assertTrue(later.allow(login, "test-address"));
    }

    @Test void duplicateAccountsAndStaleVersionsAreConflicts() throws Exception {
        String login = "user-" + UUID.randomUUID();
        UUID id = createUser(login);
        mutate(post("/api/v1/users"), root,
                Map.of("login", login, "temporaryPassword", TEMPORARY, "reason", "Duplicate"), 409);
        mutate(post("/api/v1/users/" + id + "/deactivation"), root,
                Map.of("expectedVersion", version(id) + 1, "reason", "Stale update"), 409);
    }

    @Test void permissionAuditRetainsBeforeAfterAndActorAuthorityWithoutPasswords() throws Exception {
        UUID role = createRole();
        mutate(put("/api/v1/roles/" + role + "/permissions"), root,
                Map.of("permissions", Set.of("GROUP_VIEW"), "expectedVersion", 0, "reason", "Grant reviewed read access"), 200);
        String changes = jdbc.queryForObject("SELECT safe_changes::text FROM audit_logs WHERE action = 'ROLE_PERMISSIONS_CHANGED' AND entity_id = ?", String.class, role);
        assertNotNull(changes);
        assertTrue(changes.contains("beforePermissions"));
        assertTrue(changes.contains("afterPermissions"));
        assertTrue(changes.contains("GROUP_VIEW"));
        String snapshot = jdbc.queryForObject("SELECT role_snapshot::text FROM audit_logs WHERE action = 'ROLE_PERMISSIONS_CHANGED' AND entity_id = ?", String.class, role);
        assertNotNull(snapshot);
        assertTrue(snapshot.contains("ROLE_MANAGE"));
        assertFalse(snapshot.contains("{bcrypt}"));
        assertFalse(changes.contains(PASSWORD));
    }

    @Test void userManagerCannotTakeOverHigherPrivilegeAccounts() throws Exception {
        String login = "manager-" + UUID.randomUUID();
        UUID user = createUser(login);
        readyUser(login);
        UUID role = createRole();
        mutate(put("/api/v1/roles/" + role + "/permissions"), root,
                Map.of("permissions", Set.of("USER_MANAGE"), "expectedVersion", 0, "reason", "Limited account operator"), 200);
        mutate(post("/api/v1/users/" + user + "/role-assignments"), root,
                Map.of("roleId", role, "scopeKind", "ORGANIZATION", "reason", "Account support only"), 201);
        var limited = login(login, PASSWORD);
        mvc.perform(get("/api/v1/users").secure(true).session(limited)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/roles").secure(true).session(limited)).andExpect(status().isForbidden());
        UUID administrator = rootId();
        mutate(post("/api/v1/users/" + administrator + "/deactivation"), limited,
                Map.of("expectedVersion", version(administrator), "reason", "Attempt administrator takeover"), 403);
    }

    private static final String RECOVERED="Recovered-Password-2026";
    private MvcResult issueRecovery(UUID user) throws Exception {
        return mutate(post("/api/v1/users/"+user+"/password-reset-grants"),root,Map.of("expectedVersion",version(user),"currentPassword",PASSWORD,"reason","Verified support handoff"),201);
    }
    @Test void assistedRecoveryStoresOnlyHashConsumesOnceAndRevokesExistingSessions() throws Exception {
        String login="recover-"+UUID.randomUUID();UUID user=createUser(login);var old=readyUser(login);long before=version(user);
        var issued=issueRecovery(user);String token=field(issued,"$.token");UUID id=UUID.fromString(field(issued,"$.grantId"));
        assertEquals(43,token.length());assertTrue(issued.getResponse().getHeader("Cache-Control").contains("no-store"));
        String hash=jdbc.queryForObject("SELECT token_hash FROM password_reset_grants WHERE id=?",String.class,id);assertNotEquals(token,hash);assertEquals(64,hash.length());
        mvc.perform(get("/api/v1/auth/me").secure(true).session(old)).andExpect(status().isOk());assertEquals(before,version(user));
        var anonymous=new MockHttpSession();mutate(post("/api/v1/auth/password-resets"),anonymous,Map.of("token",token,"newPassword",RECOVERED),204);assertTrue(anonymous.isInvalid());
        mvc.perform(get("/api/v1/auth/me").secure(true).session(old)).andExpect(status().isUnauthorized());
        mutate(post("/api/v1/auth/password-resets"),new MockHttpSession(),Map.of("token",token,"newPassword",PASSWORD),400);
        mutate(post("/api/v1/auth/login"),new MockHttpSession(),Map.of("login",login,"password",PASSWORD),401);login(login,RECOVERED);
        assertEquals(before+1,version(user));String audit=jdbc.queryForObject("SELECT safe_changes::text FROM audit_logs WHERE entity_id=? AND action='PASSWORD_RESET_COMPLETED'",String.class,user);
        assertFalse(audit.contains(token));assertFalse(audit.contains(RECOVERED));
    }
    @Test void recoveryRequiresReauthenticationSelfDenialAndDelegationCeiling() throws Exception {
        UUID user=createUser("recover-"+UUID.randomUUID());
        mutate(post("/api/v1/users/"+user+"/password-reset-grants"),root,Map.of("expectedVersion",version(user),"currentPassword","Wrong-Password-2026","reason","Failed reauthentication"),401);
        mutate(post("/api/v1/users/"+rootId()+"/password-reset-grants"),root,Map.of("expectedVersion",version(rootId()),"currentPassword",PASSWORD,"reason","Self recovery denied"),403);
        String operator="support-"+UUID.randomUUID();UUID limited=createUser(operator);readyUser(operator);UUID role=createRole();
        mutate(put("/api/v1/roles/"+role+"/permissions"),root,Map.of("permissions",Set.of("USER_MANAGE","PASSWORD_RESET_ISSUE"),"expectedVersion",0,"reason","Support capability"),200);
        mutate(post("/api/v1/users/"+limited+"/role-assignments"),root,Map.of("roleId",role,"scopeKind","ORGANIZATION","reason","Scoped operator"),201);var session=login(operator,PASSWORD);
        mutate(post("/api/v1/users/"+rootId()+"/password-reset-grants"),session,Map.of("expectedVersion",version(rootId()),"currentPassword",PASSWORD,"reason","No higher privilege takeover"),403);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM password_reset_grants WHERE user_id=?",Integer.class,user));
    }
    @Test void recoverySupersessionRevocationAndChangedTargetStateInvalidateSecrets() throws Exception {
        String login="recover-"+UUID.randomUUID();UUID user=createUser(login);readyUser(login);
        String first=field(issueRecovery(user),"$.token");var second=issueRecovery(user);String token=field(second,"$.token");
        mutate(post("/api/v1/auth/password-resets"),new MockHttpSession(),Map.of("token",first,"newPassword",RECOVERED),400);
        mutate(post("/api/v1/users/"+user+"/password-reset-grants/"+field(second,"$.grantId")+"/revocation"),root,Map.of("expectedVersion",version(user),"currentPassword",PASSWORD,"reason","Handoff cancelled"),204);
        mutate(post("/api/v1/auth/password-resets"),new MockHttpSession(),Map.of("token",token,"newPassword",RECOVERED),400);
        String stale=field(issueRecovery(user),"$.token");jdbc.update("UPDATE users SET authorization_version=authorization_version+1 WHERE id=?",user);
        mutate(post("/api/v1/auth/password-resets"),new MockHttpSession(),Map.of("token",stale,"newPassword",RECOVERED),400);
        String disabled=field(issueRecovery(user),"$.token");mutate(post("/api/v1/users/"+user+"/deactivation"),root,Map.of("expectedVersion",version(user),"reason","Account disabled"),200);
        mutate(post("/api/v1/auth/password-resets"),new MockHttpSession(),Map.of("token",disabled,"newPassword",RECOVERED),400);
    }
    @Test void recoveryUsesGenericInvalidResponseAndCsrfWithoutAutomaticLogin() throws Exception {
        mvc.perform(post("/api/v1/auth/password-resets").secure(true).contentType("application/json").content(json.writeValueAsString(Map.of("token","x".repeat(43),"newPassword",RECOVERED)))).andExpect(status().isForbidden());
        var bad=mutate(post("/api/v1/auth/password-resets"),new MockHttpSession(),Map.of("token","x".repeat(43),"newPassword",RECOVERED),400);
        String login="recover-"+UUID.randomUUID();UUID user=createUser(login);String token=field(issueRecovery(user),"$.token");
        mutate(post("/api/v1/auth/password-resets"),new MockHttpSession(),Map.of("token",token,"newPassword","short"),400);
        var session=new MockHttpSession();mutate(post("/api/v1/auth/password-resets"),session,Map.of("token",token,"newPassword",RECOVERED),204);
        var used=mutate(post("/api/v1/auth/password-resets"),new MockHttpSession(),Map.of("token",token,"newPassword",RECOVERED),400);
        assertEquals(field(bad,"$.code"),field(used,"$.code"));assertEquals(field(bad,"$.detail"),field(used,"$.detail"));
        mvc.perform(get("/api/v1/auth/me").secure(true)).andExpect(status().isUnauthorized());login(login,RECOVERED);
    }
    @Test void recoveryExpiryAndPersistentThrottlingAreEnforced() throws Exception {
        String login="recover-"+UUID.randomUUID();UUID user=createUser(login);String token=field(issueRecovery(user),"$.token");
        // Advance only the application clock for this service; stored token rows remain immutable.
        var service=new org.shg.users.service.PasswordRecoveryService(
                context.getBean(org.shg.users.repository.UserAccountRepository.class),context.getBean(org.shg.users.repository.PasswordResetRepository.class),guard,
                context.getBean(org.springframework.security.crypto.password.PasswordEncoder.class),context.getBean(org.shg.audit.service.AuditWriter.class),Clock.offset(Clock.systemUTC(),java.time.Duration.ofHours(2)),15);
        assertThrows(ApiException.class,()->new TransactionTemplate(transactions).executeWithoutResult(status->service.redeem(new org.shg.users.api.PasswordRecoveryController.Redeem(token,RECOVERED))));
        var limiter=new org.shg.authentication.service.PasswordResetRateLimiter(jdbc,Clock.systemUTC(),1,2);
        assertEquals(Boolean.TRUE,new TransactionTemplate(transactions).execute(status->limiter.allow("test",UUID.randomUUID().toString(),"test-address-"+user)));
        String key=UUID.randomUUID().toString();assertTrue(limiter.allow("limit",key,"unique-"+user));assertFalse(limiter.allow("limit",key,"unique-"+user));
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM password_reset_endings e JOIN password_reset_grants g ON g.id=e.grant_id WHERE g.user_id=? AND e.outcome='REDEEMED'",Integer.class,user));
        String fake="z".repeat(43),bucket=org.shg.authentication.service.PasswordResetRateLimiter.hash("recovery:redeem:key:"+fake);
        jdbc.update("INSERT INTO login_rate_buckets(key_hash,window_start,attempts) VALUES (?,CURRENT_TIMESTAMP,1000)",bucket);
        mutate(post("/api/v1/auth/password-resets"),new MockHttpSession(),Map.of("token",fake,"newPassword",RECOVERED),429);
        assertEquals(1001,jdbc.queryForObject("SELECT attempts FROM login_rate_buckets WHERE key_hash=?",Integer.class,bucket));
    }
    @Test void recoveryRechecksIssuerAuthorityEvenWithoutAuthorizationVersionChange() throws Exception {
        UUID target=createUser("recover-"+UUID.randomUUID());String support="support-"+UUID.randomUUID();UUID issuer=createUser(support);readyUser(support);UUID role=createRole();
        mutate(put("/api/v1/roles/"+role+"/permissions"),root,Map.of("permissions",Set.of("USER_MANAGE","PASSWORD_RESET_ISSUE"),"expectedVersion",0,"reason","Recovery operator"),200);
        mutate(post("/api/v1/users/"+issuer+"/role-assignments"),root,Map.of("roleId",role,"scopeKind","ORGANIZATION","reason","Recovery scope"),201);
        var operator=login(support,PASSWORD);var grant=mutate(post("/api/v1/users/"+target+"/password-reset-grants"),operator,Map.of("expectedVersion",version(target),"currentPassword",PASSWORD,"reason","Verified support identity"),201);
        jdbc.update("DELETE FROM role_permissions WHERE role_id=? AND permission_code='PASSWORD_RESET_ISSUE'",role);
        mutate(post("/api/v1/auth/password-resets"),new MockHttpSession(),Map.of("token",field(grant,"$.token"),"newPassword",RECOVERED),400);
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM password_reset_endings WHERE grant_id=?",Integer.class,UUID.fromString(field(grant,"$.grantId"))));
    }
    @Test void concurrentRecoveryRedeemsExactlyOnceAndAuditFailureKeepsCredentialUnchanged() throws Exception {
        String login="recover-"+UUID.randomUUID();UUID user=createUser(login);var issued=issueRecovery(user);String token=field(issued,"$.token");
        jdbc.execute("CREATE FUNCTION reject_reset_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.action='PASSWORD_RESET_COMPLETED' THEN RAISE EXCEPTION 'Injected reset audit failure'; END IF; RETURN NEW; END $$");
        jdbc.execute("CREATE TRIGGER reject_reset_audit BEFORE INSERT ON audit_logs FOR EACH ROW EXECUTE FUNCTION reject_reset_audit()");
        try { mutate(post("/api/v1/auth/password-resets"),new MockHttpSession(),Map.of("token",token,"newPassword",RECOVERED),500); }
        finally { jdbc.execute("DROP TRIGGER reject_reset_audit ON audit_logs");jdbc.execute("DROP FUNCTION reject_reset_audit()"); }
        assertEquals(0,jdbc.queryForObject("SELECT count(*) FROM password_reset_endings WHERE grant_id=?",Integer.class,UUID.fromString(field(issued,"$.grantId"))));
        var pool=java.util.concurrent.Executors.newFixedThreadPool(2);var start=new java.util.concurrent.CountDownLatch(1);
        try {
            java.util.concurrent.Callable<Integer> redeem=()-> { var session=new MockHttpSession();String csrf=csrf(session);start.await();return mvc.perform(post("/api/v1/auth/password-resets").secure(true).session(session).header("X-CSRF-TOKEN",csrf).contentType("application/json").content(json.writeValueAsString(Map.of("token",token,"newPassword",RECOVERED)))).andReturn().getResponse().getStatus(); };
            var one=pool.submit(redeem);var two=pool.submit(redeem);start.countDown();assertEquals(Set.of(204,400),new java.util.HashSet<>(java.util.List.of(one.get(20,java.util.concurrent.TimeUnit.SECONDS),two.get(20,java.util.concurrent.TimeUnit.SECONDS))));
        } finally { pool.shutdownNow(); }
        login(login,RECOVERED);
    }
    private UUID createUser(String login) throws Exception {
        var result = mutate(post("/api/v1/users"), root,
                Map.of("login", login, "temporaryPassword", TEMPORARY, "reason", "Create account for integration test"), 201);
        assertFalse(result.getResponse().getContentAsString().contains("passwordHash"));
        mvc.perform(get(result.getResponse().getHeader("Location")).secure(true).session(root))
                .andExpect(status().isOk()).andExpect(jsonPath("$.login").value(login)).andExpect(jsonPath("$.passwordHash").doesNotExist());
        return UUID.fromString(field(result, "$.id"));
    }
    private UUID createRole() throws Exception {
        var result = mutate(post("/api/v1/roles"), root,
                Map.of("code", "TEST_" + UUID.randomUUID().toString().replace("-", "").toUpperCase(java.util.Locale.ROOT),
                        "name", "Test role", "reason", "Create least-privilege role"), 201);
        mvc.perform(get(result.getResponse().getHeader("Location")).secure(true).session(root)).andExpect(status().isOk());
        return UUID.fromString(field(result, "$.id"));
    }
    private MockHttpSession readyUser(String login) throws Exception {
        var temporary = login(login, TEMPORARY);
        mutate(post("/api/v1/auth/password-changes"), temporary,
                Map.of("currentPassword", TEMPORARY, "newPassword", PASSWORD), 204);
        return login(login, PASSWORD);
    }
    private MockHttpSession login(String login, String password) throws Exception {
        var session = new MockHttpSession();
        mutate(post("/api/v1/auth/login"), session, Map.of("login", login, "password", password), 200);
        return session;
    }
    private String csrf(MockHttpSession session) throws Exception {
        return field(mvc.perform(get("/api/v1/auth/csrf").secure(true).session(session))
                .andExpect(status().isOk()).andReturn(), "$.token");
    }
    private MvcResult mutate(MockHttpServletRequestBuilder request, MockHttpSession session, Object body, int status) throws Exception {
        return mvc.perform(request.secure(true).session(session).with(validSession(session)).header("X-CSRF-TOKEN", csrf(session))
                .contentType("application/json").content(json.writeValueAsString(body)))
                .andExpect(status().is(status)).andReturn();
    }
    private String field(MvcResult result, String path) throws Exception { return JsonPath.read(result.getResponse().getContentAsString(), path); }
    private org.springframework.test.web.servlet.request.RequestPostProcessor validSession(MockHttpSession session) {
        return request -> {
            request.setRequestedSessionId(session.getId());
            request.setRequestedSessionIdValid(true);
            return request;
        };
    }
    private long version(UUID id) { return jdbc.queryForObject("SELECT version FROM users WHERE id = ?", Long.class, id); }
    private UUID rootId() { return jdbc.queryForObject("SELECT id FROM users WHERE login_normalized = ?", UUID.class, ROOT); }
}
