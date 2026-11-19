package org.shg.loans;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.Executors;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.shg.authorization.domain.Permission;
import org.shg.users.service.BootstrapAccountService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"shg.security.login-account-limit=1000", "shg.security.login-address-limit=10000"})
@AutoConfigureMockMvc @Testcontainers
class BankLoanSecurityIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");
    static final String PASSWORD = "Loan-Password-2026", TEMP = "Temporary-Loan-2026";
    static String encoded;
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired BootstrapAccountService bootstrap;
    @Autowired PasswordEncoder passwords;
    final JsonMapper json = JsonMapper.builder().build();
    final LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
    MockHttpSession root;
    UUID rootId;
    record Actor(UUID id, MockHttpSession session) { }
    record Grant(UUID group, Set<Permission> permissions) { }
    record Lender(UUID bank, UUID branch) { }
    record Captured(UUID loan, UUID version, long loanVersion) { }
    @BeforeEach void setup() throws Exception {
        if (Integer.valueOf(0).equals(jdbc.queryForObject("SELECT count(*) FROM users", Integer.class))) {
            bootstrap.initialize("loan-admin", TEMP, Set.of(Permission.GEOGRAPHY_MANAGE, Permission.GROUP_CREATE,
                    Permission.GROUP_VIEW, Permission.BANK_MANAGE, Permission.LOAN_CREATE, Permission.LOAN_VIEW,
                    Permission.LOAN_UPDATE, Permission.LOAN_ACCOUNT_VIEW, Permission.LOAN_SCHEDULE_MANAGE));
            var session = login("loan-admin", TEMP);
            send(post("/api/v1/auth/password-changes"), session, Map.of("currentPassword", TEMP, "newPassword", PASSWORD), 204);
        }
        root = login("loan-admin", PASSWORD);
        rootId = jdbc.queryForObject("SELECT id FROM users WHERE login_normalized = 'loan-admin'", UUID.class);
        if (encoded == null) { encoded = passwords.encode(PASSWORD); }
    }

    @Test void scopeFiltersLoanCountsPagingDetailsAndNestedHistory() throws Exception {
        UUID a = group(), b = group(); Lender lender = lender();
        Captured own = register(a, lender), hidden = register(b, lender);
        Actor reader = actor(new Grant(a, Set.of(Permission.LOAN_VIEW)));
        mvc.perform(get("/api/v1/loans?size=1").secure(true).session(reader.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].id").value(own.loan().toString()));
        mvc.perform(get("/api/v1/loans?page=1&size=1").secure(true).session(reader.session())).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items").isEmpty());
        read("/api/v1/loans/" + hidden.loan(), reader.session(), 404);
        read("/api/v1/groups/" + b + "/loans", reader.session(), 404);
        read("/api/v1/loans/" + own.loan() + "/term-versions/" + hidden.version(), reader.session(), 404);
        read("/api/v1/loans/" + hidden.loan() + "/term-versions", reader.session(), 404);
    }
    @Test void fullBankReferencesRequireTheirOwnScopedPermissionAndNeverEnterAuditOrReplayPayload() throws Exception {
        UUID a = group(), b = group(); Captured loan = register(a, lender());
        Actor wrong = actor(new Grant(a, Set.of(Permission.LOAN_VIEW)), new Grant(b, Set.of(Permission.LOAN_ACCOUNT_VIEW)));
        String response = body(read("/api/v1/loans/" + loan.loan(), wrong.session(), 200));
        assertFalse(response.contains("123456789012")); assertTrue(response.contains("****9012"));
        Actor permitted = actor(new Grant(a, Set.of(Permission.LOAN_VIEW, Permission.LOAN_ACCOUNT_VIEW)));
        assertTrue(body(read("/api/v1/loans/" + loan.loan(), permitted.session(), 200)).contains("123456789012"));
        assertFalse(jdbc.queryForObject("SELECT safe_changes::text FROM audit_logs WHERE entity_id = ? AND action = 'LOAN_REGISTERED'", String.class, loan.loan()).contains("123456789012"));
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM idempotency_records WHERE result_json LIKE '%123456789012%'", Integer.class));
    }
    @Test void loanRegistrationIsExactDraftOnlyAndHasNoBalanceOrActivationApi() throws Exception {
        UUID group = group(); Lender lender = lender();
        var data = registration(lender); var terms = terms(); terms.put("sanctionedAmount", "99999999999999999.99"); data.put("terms", terms);
        Captured loan = captured(send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key()), root, data, 201));
        read("/api/v1/loans/" + loan.loan(), root, 200).getResponse();
        mvc.perform(get("/api/v1/loans/" + loan.loan()).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT")).andExpect(jsonPath("$.latestTerms.facts.sanctionedAmount").value("99999999999999999.99"))
                .andExpect(jsonPath("$.outstandingBalance").doesNotExist());
        assertEquals("99999999999999999.99", jdbc.queryForObject("SELECT sanctioned_amount::text FROM loan_term_versions WHERE id = ?", String.class, loan.version()));
        send(post("/api/v1/loans/" + loan.loan() + "/activation"), root, Map.of(), 404);
        send(patch("/api/v1/loans/" + loan.loan()), root, Map.of("status", "ACTIVE"), 405);
    }
    @Test void malformedMoneyUnknownFieldsAndMissingRetryKeyCannotRegisterLoans() throws Exception {
        UUID group = group(); Lender lender = lender(); var data = registration(lender);
        send(post("/api/v1/groups/" + group + "/loans"), root, data, 400);
        data.put("status", "ACTIVE"); send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key()), root, data, 400); data.remove("status");
        for (Object bad : List.of(100, 12.34, "12.345", "1e2", "-1", "100000000000000000.00")) {
            var facts = terms(); facts.put("sanctionedAmount", bad); data.put("terms", facts);
            send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key()), root, data, 400);
        }
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM shg_loans WHERE group_id = ?", Integer.class, group));
    }
    @Test void retryReplaysOriginalResultAfterBankDeactivationButConflictingPayloadIsRejected() throws Exception {
        UUID group = group(); Lender lender = lender(); var data = registration(lender); String key = key();
        var first = send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key), root, data, 201);
        deactivate(lender);
        assertEquals(body(first), body(send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key), root, data, 201)));
        data.put("reason", "Changed request"); send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key), root, data, 409);
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM shg_loans WHERE group_id = ?", Integer.class, group));
        send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key()), root, registration(lender), 409);
        read("/api/v1/loans/" + captured(first).loan(), root, 200);
    }
    @Test void retryReauthorizesAndCannotReplayAfterGroupGrantRevocation() throws Exception {
        UUID group = group(); Lender lender = lender(); Actor writer = actor(new Grant(group, Set.of(Permission.LOAN_CREATE)));
        String key = key(); var data = registration(lender);
        send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key), writer.session(), data, 201);
        jdbc.update("UPDATE user_group_assignments SET valid_to = CURRENT_TIMESTAMP WHERE user_role_id IN (SELECT id FROM user_roles WHERE user_id = ?)", writer.id());
        send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key), writer.session(), data, 404);
    }
    @Test void simultaneousIdenticalRetriesCreateExactlyOneRegistration() throws Exception {
        UUID group = group(); Lender lender = lender(); String key = key(), token = csrf(root); String data = json.writeValueAsString(registration(lender));
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> rawRegister(group, key, token, data)); var b = pool.submit(() -> rawRegister(group, key, token, data));
            var first = a.get(); var second = b.get(); assertEquals(201, first.getResponse().getStatus()); assertEquals(201, second.getResponse().getStatus());
            assertEquals(body(first), body(second));
        } finally { pool.shutdownNow(); }
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM shg_loans WHERE group_id = ?", Integer.class, group));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM loan_term_versions t JOIN shg_loans l ON l.id=t.loan_id WHERE l.group_id = ?", Integer.class, group));
    }
    @Test void termRevisionsPreserveHistoryAndFutureFactsDoNotBecomeEffectiveEarly() throws Exception {
        Captured loan = register(group(), lender()); var facts = terms(); facts.put("effectiveFrom", today.plusMonths(1).toString()); facts.put("sanctionedAmount", "120000.00");
        var data = Map.of("terms", facts, "expectedVersion", loan.loanVersion(), "reason", "Bank revision"); String key = key();
        var revision = send(post("/api/v1/loans/" + loan.loan() + "/term-versions").header("Idempotency-Key", key), root, data, 201);
        mvc.perform(get("/api/v1/loans/" + loan.loan()).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.latestTerms.revision").value(2)).andExpect(jsonPath("$.effectiveTermsVersionId").value(loan.version().toString()));
        read("/api/v1/loans/" + loan.loan() + "/term-versions/" + loan.version(), root, 200);
        send(post("/api/v1/loans/" + loan.loan() + "/term-versions").header("Idempotency-Key", key()), root, data, 409);
        assertEquals(body(revision), body(send(post("/api/v1/loans/" + loan.loan() + "/term-versions").header("Idempotency-Key", key), root, data, 201)));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM loan_term_versions WHERE loan_id = ?", Integer.class, loan.loan()));
    }
    @Test void schedulesCaptureBankFactsAndLeaveUnknownComponentsUnknown() throws Exception {
        Captured loan = register(group(), lender()); var data = schedule(loan); String key = key();
        var captured = send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key), root, data, 201);
        UUID id = UUID.fromString(field(captured, "$.versionId"));
        mvc.perform(get("/api/v1/loans/" + loan.loan() + "/schedule-versions/" + id).secure(true).session(root))
                .andExpect(status().isOk()).andExpect(jsonPath("$.captureState").value("CAPTURED"))
                .andExpect(jsonPath("$.totalScheduledAmount").value("0.30")).andExpect(jsonPath("$.installmentCount").value(1));
        mvc.perform(get("/api/v1/loans/" + loan.loan() + "/schedule-versions/" + id + "/installments").secure(true).session(root))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].total").value("0.30")).andExpect(jsonPath("$.items[0].principal").isEmpty());
        assertEquals(body(captured), body(send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key), root, data, 201)));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM loan_schedule_versions WHERE loan_id = ?", Integer.class, loan.loan()));
    }
    @Test void invalidBreakdownsAndDuplicateInstallmentsRollbackWithoutAdvancingLoanVersion() throws Exception {
        Captured loan = register(group(), lender()); var data = schedule(loan);
        data.put("installments", List.of(Map.of("installmentNumber", 1, "dueDate", today.toString(), "principal", "0.10", "total", "0.30")));
        send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key()), root, data, 400);
        var row = Map.of("installmentNumber", 1, "dueDate", today.toString(), "principal", "0.10", "interest", "0.20", "charges", "0.01", "total", "0.30");
        data.put("installments", List.of(row)); send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key()), root, data, 400);
        var repeated = Map.of("installmentNumber", 1, "dueDate", today.toString(), "total", "0.30");
        data.put("installments", List.of(repeated, repeated)); send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key()), root, data, 400);
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM loan_schedule_versions WHERE loan_id = ?", Integer.class, loan.loan()));
        assertEquals(loan.loanVersion(), jdbc.queryForObject("SELECT version FROM shg_loans WHERE id = ?", Long.class, loan.loan()));
    }
    @Test void crossLoanTermsAndScheduleIdentifiersAreRejected() throws Exception {
        UUID group = group(); Lender lender = lender(); Captured a = register(group, lender), b = register(group, lender);
        var data = schedule(a); data.put("termsVersionId", b.version());
        send(post("/api/v1/loans/" + a.loan() + "/schedule-versions").header("Idempotency-Key", key()), root, data, 404);
        var result = send(post("/api/v1/loans/" + b.loan() + "/schedule-versions").header("Idempotency-Key", key()), root, schedule(b), 201);
        read("/api/v1/loans/" + a.loan() + "/schedule-versions/" + field(result, "$.versionId"), root, 404);
        assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO loan_schedule_versions(id,loan_id,terms_version_id,revision,effective_from,source_reference,reason,created_by) VALUES (?,?,?,1,CURRENT_DATE,'Bank','Mismatch',?)",
                UUID.randomUUID(), a.loan(), b.version(), rootId));
    }
    @Test void registeredFinancialSnapshotsCannotBeEditedDeletedOrTruncated() throws Exception {
        Captured loan = register(group(), lender());
        send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key()), root, schedule(loan), 201);
        for (String table : List.of("loan_term_versions", "loan_schedule_versions", "loan_schedules")) {
            assertThrows(DataAccessException.class, () -> jdbc.update("DELETE FROM " + table));
            assertThrows(DataAccessException.class, () -> jdbc.update("UPDATE " + table + " SET loan_id = loan_id"));
        }
        assertThrows(DataAccessException.class, () -> jdbc.execute("TRUNCATE loan_term_versions, loan_schedule_versions, loan_schedules, shg_loans CASCADE"));
    }
    @Test void auditFailureRollsBackLoanSnapshotsAndIdempotencyRecords() throws Exception {
        UUID group = group(); Lender lender = lender(); long before = jdbc.queryForObject("SELECT count(*) FROM idempotency_records", Long.class);
        rejectAudit("LOAN_REGISTERED");
        try {
            send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key()), root, registration(lender), 500);
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM shg_loans WHERE group_id = ?", Integer.class, group));
            assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM idempotency_records", Long.class));
        } finally { restoreAudit(); }
    }
    @Test void scheduleAuditFailureRollsBackAllRowsAndParentVersion() throws Exception {
        Captured loan = register(group(), lender()); rejectAudit("LOAN_SCHEDULE_CAPTURED");
        try {
            send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key()), root, schedule(loan), 500);
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM loan_schedule_versions WHERE loan_id = ?", Integer.class, loan.loan()));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM loan_schedules WHERE loan_id = ?", Integer.class, loan.loan()));
            assertEquals(loan.loanVersion(), jdbc.queryForObject("SELECT version FROM shg_loans WHERE id = ?", Long.class, loan.loan()));
        } finally { restoreAudit(); }
    }
    @Test void bankManagementRequiresOrganizationPermissionAndUpdatesRejectStaleVersions() throws Exception {
        UUID group = group(); Lender lender = lender(); Actor scoped = actor(new Grant(group, Set.of(Permission.LOAN_VIEW, Permission.BANK_MANAGE)));
        read("/api/v1/banks", scoped.session(), 200);
        send(post("/api/v1/banks"), scoped.session(), Map.of("code", "NO", "name", "No management grant", "reason", "Attempt"), 403);
        send(patch("/api/v1/banks/" + lender.bank()), root, Map.of("code", "CHANGED", "name", "Changed", "active", true, "expectedVersion", 9, "reason", "Stale"), 409);
        var data = new HashMap<String, Object>(); data.put("code", "BRANCH"); data.put("name", "Branch"); data.put("active", true); data.put("expectedVersion", 0); data.put("reason", "Injection"); data.put("bankId", UUID.randomUUID());
        send(patch("/api/v1/branches/" + lender.branch()), root, data, 400);
        Actor none = actor(); read("/api/v1/banks", none.session(), 403);
        Captured loan = register(group, lender);
        send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key()), scoped.session(), schedule(loan), 404);
    }
    @Test void groupPermissionsCannotBeBorrowedForLoanWrites() throws Exception {
        UUID a = group(), b = group(); Lender lender = lender(); Captured loan = register(a, lender);
        Actor wrong = actor(new Grant(b, Set.of(Permission.LOAN_CREATE, Permission.LOAN_UPDATE, Permission.LOAN_SCHEDULE_MANAGE)));
        send(post("/api/v1/groups/" + a + "/loans").header("Idempotency-Key", key()), wrong.session(), registration(lender), 404);
        send(post("/api/v1/loans/" + loan.loan() + "/term-versions").header("Idempotency-Key", key()), wrong.session(),
                Map.of("terms", terms(), "expectedVersion", loan.loanVersion(), "reason", "Denied"), 404);
        send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key()), wrong.session(), schedule(loan), 404);
    }

    @Test void concurrentTermAmendmentsRejectTheStaleWriter() throws Exception {
        Captured loan = register(group(), lender()); String token = csrf(root);
        String data = json.writeValueAsString(Map.of("terms", terms(), "expectedVersion", loan.loanVersion(), "reason", "Concurrent bank revision"));
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> rawRevise(loan.loan(), key(), token, data));
            var b = pool.submit(() -> rawRevise(loan.loan(), key(), token, data));
            assertEquals(Set.of(201, 409), Set.of(a.get(), b.get()));
        } finally { pool.shutdownNow(); }
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM loan_term_versions WHERE loan_id = ?", Integer.class, loan.loan()));
    }
    @Test void correctedScheduleRetainsItsPredecessorAndAcceptsAnExactCompleteBreakdown() throws Exception {
        Captured loan = register(group(), lender()); String key = key(); var original = schedule(loan);
        var first = send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key), root, original, 201);
        var correction = schedule(loan); correction.put("expectedVersion", loan.loanVersion() + 1);
        correction.put("installments", List.of(Map.of("installmentNumber", 1, "dueDate", today.toString(), "principal", "0.10", "interest", "0.20", "charges", "0.00", "total", "0.30")));
        var second = send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key()), root, correction, 201);
        assertNotEquals(field(first, "$.versionId"), field(second, "$.versionId"));
        read("/api/v1/loans/" + loan.loan() + "/schedule-versions/" + field(first, "$.versionId"), root, 200);
        assertEquals(body(first), body(send(post("/api/v1/loans/" + loan.loan() + "/schedule-versions").header("Idempotency-Key", key), root, original, 201)));
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM loan_schedule_versions WHERE loan_id = ?", Integer.class, loan.loan()));
    }
    @Test void databaseRequiresInitialTermsAndUniqueGroupRegistrationReference() throws Exception {
        UUID group = group(); Lender lender = lender(); var data = registration(lender);
        send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key()), root, data, 201);
        send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key()), root, data, 409);
        assertThrows(DataAccessException.class, () -> jdbc.update("INSERT INTO shg_loans(id,group_id,branch_id,registration_reference,currency,created_by) VALUES (?,?,?,'missing-terms','INR',?)",
                UUID.randomUUID(), group, lender.branch(), rootId));
    }

    private UUID group() throws Exception {
        UUID village = UUID.fromString(field(send(post("/api/v1/geographical-units"), root, Map.of("code", "V" + key(), "name", "Village", "type", "VILLAGE", "reason", "Reference"), 201), "$.id"));
        return UUID.fromString(field(send(post("/api/v1/groups"), root, Map.of("code", "G" + key(), "name", "Loan group", "villageId", village, "reason", "Reference"), 201), "$.id"));
    }
    private Lender lender() throws Exception {
        UUID bank = UUID.fromString(field(send(post("/api/v1/banks"), root, Map.of("code", "B" + key(), "name", "Bank", "reason", "Reference"), 201), "$.id"));
        UUID branch = UUID.fromString(field(send(post("/api/v1/banks/" + bank + "/branches"), root,
                Map.of("code", "BRANCH", "name", "Branch", "routingReference", "BANK-ROUTING", "reason", "Reference"), 201), "$.id"));
        return new Lender(bank, branch);
    }
    private void deactivate(Lender lender) throws Exception {
        String code = jdbc.queryForObject("SELECT code FROM banks WHERE id = ?", String.class, lender.bank());
        send(patch("/api/v1/banks/" + lender.bank()), root, Map.of("code", code, "name", "Bank", "active", false, "expectedVersion", 0, "reason", "Retired bank"), 200);
    }
    private Captured register(UUID group, Lender lender) throws Exception {
        return captured(send(post("/api/v1/groups/" + group + "/loans").header("Idempotency-Key", key()), root, registration(lender), 201));
    }
    private Captured captured(MvcResult result) throws Exception {
        Number version = JsonPath.read(body(result), "$.loanVersion");
        return new Captured(UUID.fromString(field(result, "$.loanId")), UUID.fromString(field(result, "$.versionId")), version.longValue());
    }
    private Map<String, Object> registration(Lender lender) { return new HashMap<>(Map.of("branchId", lender.branch(), "registrationReference", "REF-" + key(), "terms", terms(), "reason", "Bank letter captured")); }
    private Map<String, Object> terms() {
        return new HashMap<>(Map.of("effectiveFrom", today.toString(), "sanctionedAmount", "100000.00", "disbursedAmount", "90000.00", "sanctionDate", today.toString(),
                "disbursementDate", today.toString(), "accountReference", "123456789012", "tenure", "Bank stated term", "frequency", "IRREGULAR", "sourceReference", "Bank letter 1"));
    }
    private Map<String, Object> schedule(Captured loan) {
        return new HashMap<>(Map.of("termsVersionId", loan.version(), "effectiveFrom", today.toString(), "sourceReference", "Bank schedule", "expectedVersion", loan.loanVersion(),
                "installments", List.of(Map.of("installmentNumber", 1, "dueDate", today.plusMonths(1).toString(), "total", "0.30")), "reason", "Capture supplied schedule"));
    }
    private Actor actor(Grant... grants) throws Exception {
        UUID id = UUID.randomUUID(); String login = "loan-" + id;
        jdbc.update("INSERT INTO users(id,login_normalized,password_hash,active,must_change_password) VALUES (?,?,?,TRUE,FALSE)", id, login, encoded);
        for (Grant grant : grants) {
            UUID role = UUID.randomUUID(), assignment = UUID.randomUUID();
            jdbc.update("INSERT INTO roles(id,code,display_name) VALUES (?,?,'Loan fixture')", role, "R_" + key());
            for (Permission permission : grant.permissions()) { jdbc.update("INSERT INTO role_permissions(role_id,permission_code) VALUES (?,?)", role, permission.name()); }
            Timestamp from = Timestamp.from(Instant.now().minusSeconds(60));
            jdbc.update("INSERT INTO user_roles(id,user_id,role_id,valid_from,granted_by) VALUES (?,?,?,?,?)", assignment, id, role, from, rootId);
            jdbc.update("INSERT INTO user_group_assignments(id,user_role_id,group_id,valid_from,granted_by) VALUES (?,?,?,?,?)", UUID.randomUUID(), assignment, grant.group(), from, rootId);
        }
        return new Actor(id, login(login, PASSWORD));
    }
    private void rejectAudit(String action) {
        jdbc.execute("CREATE FUNCTION test_reject_loan_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.action = '" + action + "' THEN RAISE EXCEPTION 'injected failure'; END IF; RETURN NEW; END; $$");
        jdbc.execute("CREATE TRIGGER test_loan_audit BEFORE INSERT ON audit_logs FOR EACH ROW EXECUTE FUNCTION test_reject_loan_audit()");
    }
    private void restoreAudit() { jdbc.execute("DROP TRIGGER test_loan_audit ON audit_logs"); jdbc.execute("DROP FUNCTION test_reject_loan_audit()"); }
    private String key() { return UUID.randomUUID().toString(); }
    private MvcResult rawRegister(UUID group, String key, String token, String data) throws Exception {
        return mvc.perform(post("/api/v1/groups/" + group + "/loans").secure(true).session(root).header("X-CSRF-TOKEN", token)
                .header("Idempotency-Key", key).contentType("application/json").content(data)).andReturn();
    }
    private int rawRevise(UUID loan, String key, String token, String data) throws Exception {
        return mvc.perform(post("/api/v1/loans/" + loan + "/term-versions").secure(true).session(root).header("X-CSRF-TOKEN", token)
                .header("Idempotency-Key", key).contentType("application/json").content(data)).andReturn().getResponse().getStatus();
    }
    private MockHttpSession login(String login, String password) throws Exception {
        var session = new MockHttpSession(); send(post("/api/v1/auth/login"), session, Map.of("login", login, "password", password), 200); return session;
    }
    private String csrf(MockHttpSession session) throws Exception { return field(read("/api/v1/auth/csrf", session, 200), "$.token"); }
    private MvcResult read(String path, MockHttpSession session, int expected) throws Exception {
        return mvc.perform(get(path).secure(true).session(session)).andExpect(status().is(expected)).andReturn();
    }
    private MvcResult send(MockHttpServletRequestBuilder request, MockHttpSession session, Object data, int expected) throws Exception {
        return mvc.perform(request.secure(true).session(session).with(r -> { r.setRequestedSessionId(session.getId()); r.setRequestedSessionIdValid(true); return r; })
                .header("X-CSRF-TOKEN", csrf(session)).contentType("application/json").content(json.writeValueAsString(data))).andExpect(status().is(expected)).andReturn();
    }
    private String body(MvcResult result) throws Exception { return result.getResponse().getContentAsString(StandardCharsets.UTF_8); }
    private String field(MvcResult result, String path) throws Exception { return JsonPath.read(body(result), path); }
}
