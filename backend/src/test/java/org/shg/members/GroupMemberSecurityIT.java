package org.shg.members;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.shg.authorization.domain.Permission;
import org.shg.users.service.BootstrapAccountService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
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

@SpringBootTest(properties = {"shg.security.login-account-limit=1000", "shg.security.login-address-limit=10000"})
@AutoConfigureMockMvc
@Testcontainers
class GroupMemberSecurityIT {
    @Container static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");
    static final String PASSWORD = "Domain-Password-2026";
    static final String TEMP = "Initial-Password-2026";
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
    record Region(UUID district, UUID blockA, UUID villageA, UUID blockB, UUID villageB) { }
    record Enrollment(UUID member, UUID membership) { }
    record Actor(UUID id, String login, MockHttpSession session) { }
    record Grant(Set<Permission> permissions, String scope, UUID target, boolean descendants) { }

    @BeforeEach void administrator() throws Exception {
        if (Integer.valueOf(0).equals(jdbc.queryForObject("SELECT count(*) FROM users", Integer.class))) {
            bootstrap.initialize("domain-admin", TEMP, Set.of(Permission.GEOGRAPHY_MANAGE, Permission.GROUP_CREATE,
                    Permission.GROUP_VIEW, Permission.GROUP_UPDATE, Permission.MEMBER_CREATE,
                    Permission.MEMBER_VIEW, Permission.MEMBER_UPDATE, Permission.MEMBER_CONTACT_VIEW));
            var setup = login("domain-admin", TEMP);
            send(post("/api/v1/auth/password-changes"), setup, Map.of("currentPassword", TEMP, "newPassword", PASSWORD), 204);
        }
        root = login("domain-admin", PASSWORD);
        rootId = jdbc.queryForObject("SELECT id FROM users WHERE login_normalized = 'domain-admin'", UUID.class);
        if (encoded == null) { encoded = passwords.encode(PASSWORD); }
    }

    @Test void groupAndMemberListsFilterBeforePaginationAndDoNotLeakOtherGroups() throws Exception {
        Region region = region();
        UUID a = group(region.villageA(), "Assigned group");
        UUID b = group(region.villageB(), "Unassigned group");
        Enrollment own = enroll(a, "Own member", "9000000001", today.minusDays(10), null);
        Enrollment other = enroll(b, "Hidden member", "9000000002", today.minusDays(10), null);
        Actor leader = actor(new Grant(Set.of(Permission.GROUP_VIEW, Permission.MEMBER_VIEW), "GROUP", a, false));
        mvc.perform(get("/api/v1/groups?size=1").secure(true).session(leader.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].id").value(a.toString()));
        mvc.perform(get("/api/v1/groups?page=1&size=1").secure(true).session(leader.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(get("/api/v1/groups/" + b).secure(true).session(leader.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/groups/" + b + "/members").secure(true).session(leader.session())).andExpect(status().isNotFound());
        var visible = mvc.perform(get("/api/v1/members?size=1").secure(true).session(leader.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].id").value(own.member().toString())).andReturn();
        assertFalse(body(visible).contains("9000000001"));
        assertFalse(body(visible).contains(other.member().toString()));
        mvc.perform(get("/api/v1/members/" + other.member()).secure(true).session(leader.session())).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/members?search=Hidden").secure(true).session(leader.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test void geographyAssignmentsRequireDescendantExpansionAndRevealNoSiblingUnits() throws Exception {
        Region region = region();
        UUID a = group(region.villageA(), "Area group");
        group(region.villageB(), "Other area");
        Actor exact = actor(new Grant(Set.of(Permission.GROUP_VIEW), "GEOGRAPHY", region.blockA(), false));
        mvc.perform(get("/api/v1/groups").secure(true).session(exact.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        Actor area = actor(new Grant(Set.of(Permission.GROUP_VIEW), "GEOGRAPHY", region.blockA(), true));
        mvc.perform(get("/api/v1/groups").secure(true).session(area.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].id").value(a.toString()));
        var locations = mvc.perform(get("/api/v1/geographical-units?size=100").secure(true).session(area.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3)).andReturn();
        assertFalse(body(locations).contains(region.villageB().toString()));
        assertFalse(body(locations).contains(region.blockB().toString()));
        mvc.perform(get("/api/v1/geographical-units/" + region.villageB()).secure(true).session(area.session())).andExpect(status().isNotFound());
    }

    @Test void contactPermissionCannotBorrowAnotherRoleOrGroupScope() throws Exception {
        Region region = region();
        UUID a = group(region.villageA(), "A");
        UUID b = group(region.villageB(), "B");
        Enrollment member = enroll(a, "Contact member", "9876501234", today.minusDays(1), null);
        Actor wrong = actor(new Grant(Set.of(Permission.MEMBER_VIEW), "GROUP", a, false),
                new Grant(Set.of(Permission.MEMBER_CONTACT_VIEW), "GROUP", b, false));
        mvc.perform(get("/api/v1/members/" + member.member()).secure(true).session(wrong.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.contactsVisible").value(false));
        Actor allowed = actor(new Grant(Set.of(Permission.MEMBER_VIEW, Permission.MEMBER_CONTACT_VIEW), "GROUP", a, false));
        mvc.perform(get("/api/v1/members/" + member.member()).secure(true).session(allowed.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.contacts.mobile").value("9876501234"));
    }

    @Test void registeringAPersonDoesNotCreateAnAccountAndSupportsTamilAndDuplicatePhones() throws Exception {
        Region region = region(); UUID group = group(region.villageA(), "மகளிர் குழு");
        int accounts = jdbc.queryForObject("SELECT count(*) FROM users", Integer.class);
        Enrollment first = enroll(group, "தமிழ்செல்வி", "9000012345", today.minusDays(2), null);
        enroll(group, "Another person", "9000012345", today.minusDays(2), null);
        mvc.perform(get("/api/v1/members/" + first.member()).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("தமிழ்செல்வி"));
        assertEquals(accounts, jdbc.queryForObject("SELECT count(*) FROM users", Integer.class));
    }

    @Test void exitPreservesHistoryAndRedactsHistoricalContacts() throws Exception {
        Region region = region(); UUID group = group(region.villageA(), "History");
        Enrollment member = enroll(group, "Exited membership", "9000022222", today.minusDays(10), null);
        send(post("/api/v1/groups/" + group + "/memberships/" + member.membership() + "/exit"), root,
                Map.of("endDate", today.toString(), "expectedVersion", 0, "reason", "Member exited"), 204);
        mvc.perform(get("/api/v1/members/" + member.member() + "/memberships").secure(true).session(root))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items[0].state").value("EXITED"));
        mvc.perform(get("/api/v1/members/" + member.member()).secure(true).session(root))
                .andExpect(status().isOk()).andExpect(jsonPath("$.contactsVisible").value(false));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM members WHERE id = ?", Integer.class, member.member()));
        assertEquals("ACTIVE", jdbc.queryForObject("SELECT status FROM members WHERE id = ?", String.class, member.member()));
    }

    @Test void mismatchedGroupMembershipIdsCannotEndAnotherGroupsRecord() throws Exception {
        Region region = region(); UUID a = group(region.villageA(), "A"); UUID b = group(region.villageB(), "B");
        Enrollment member = enroll(b, "Protected", null, today.minusDays(2), null);
        Actor updater = actor(new Grant(Set.of(Permission.MEMBER_UPDATE), "GROUP", a, false));
        send(post("/api/v1/groups/" + a + "/memberships/" + member.membership() + "/exit"), updater.session(),
                Map.of("endDate", today.toString(), "expectedVersion", 0, "reason", "Attempt ID substitution"), 404);
        assertNull(jdbc.queryForObject("SELECT end_date FROM group_memberships WHERE id = ?", LocalDate.class, member.membership()));
    }

    @Test void inaccessiblePersonCannotBeAttachedToAnAssignedGroup() throws Exception {
        Region region = region(); UUID a = group(region.villageA(), "A"); UUID b = group(region.villageB(), "B");
        Enrollment member = enroll(b, "Hidden person", null, today.minusDays(2), null);
        Actor assistant = actor(new Grant(Set.of(Permission.MEMBER_CREATE, Permission.MEMBER_VIEW), "GROUP", a, false));
        send(post("/api/v1/groups/" + a + "/memberships"), assistant.session(),
                Map.of("memberId", member.member(), "startDate", today.toString(), "reason", "Attempt attachment"), 404);
    }

    @Test void sharedPersonUpdatesRequireEveryLinkedContextAndHistoryStaysScoped() throws Exception {
        Region region = region(); UUID a = group(region.villageA(), "A"); UUID b = group(region.villageB(), "B");
        Enrollment member = enroll(a, "Shared person", null, today.minusDays(10), null);
        jdbc.update("INSERT INTO group_memberships(id, member_id, group_id, start_date, created_by) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), member.member(), b, today.minusDays(5), rootId);
        Actor leader = actor(new Grant(Set.of(Permission.MEMBER_VIEW, Permission.MEMBER_UPDATE), "GROUP", a, false));
        mvc.perform(get("/api/v1/members/" + member.member() + "/memberships").secure(true).session(leader.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1)).andExpect(jsonPath("$.items[0].groupId").value(a.toString()));
        send(patch("/api/v1/members/" + member.member()), leader.session(),
                Map.of("name", "Unauthorized shared edit", "status", "ACTIVE", "expectedVersion", 0, "reason", "Attempt edit"), 403);
        assertEquals("Shared person", jdbc.queryForObject("SELECT name FROM members WHERE id = ?", String.class, member.member()));
    }

    @Test void overlappingPeriodsAreRejectedAndUnconfirmedCrossGroupJoinsStayBlocked() throws Exception {
        Region region = region(); UUID a = group(region.villageA(), "A"); UUID b = group(region.villageB(), "B");
        Enrollment member = enroll(a, "Membership policy", null, today.minusDays(10), null);
        var same = send(post("/api/v1/groups/" + a + "/memberships"), root,
                Map.of("memberId", member.member(), "startDate", today.toString(), "reason", "Duplicate period"), 409);
        assertEquals("MEMBERSHIP_OVERLAP", field(same, "$.code"));
        var cross = send(post("/api/v1/groups/" + b + "/memberships"), root,
                Map.of("memberId", member.member(), "startDate", today.toString(), "reason", "Await policy"), 409);
        assertEquals("MEMBERSHIP_POLICY_UNCONFIRMED", field(cross, "$.code"));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO group_memberships(id, member_id, group_id, start_date, created_by) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), member.member(), a, today, rootId));
    }

    @Test void concurrentJoiningCreatesOnlyOneNewPeriod() throws Exception {
        Region region = region(); UUID group = group(region.villageA(), "Concurrent");
        Enrollment member = enroll(group, "Returning person", null, today.minusDays(10), today.minusDays(1));
        var one = login("domain-admin", PASSWORD); var two = login("domain-admin", PASSWORD);
        String tokenOne = csrf(one); String tokenTwo = csrf(two);
        String payload = json.writeValueAsString(Map.of("memberId", member.member(), "startDate", today.toString(), "reason", "Returning membership"));
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> rawJoin(group, one, tokenOne, payload));
            var second = pool.submit(() -> rawJoin(group, two, tokenTwo, payload));
            assertEquals(Set.of(201, 409), Set.of(first.get(20, java.util.concurrent.TimeUnit.SECONDS), second.get(20, java.util.concurrent.TimeUnit.SECONDS)));
        } finally { pool.shutdownNow(); }
        assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM group_memberships WHERE member_id = ? AND group_id = ?", Integer.class, member.member(), group));
    }

    @Test void geographyCyclesAndChangingAReferencedVillageTypeAreRejected() throws Exception {
        Region region = region(); group(region.villageA(), "Located group");
        send(patch("/api/v1/geographical-units/" + region.district()), root,
                Map.of("code", geoCode(region.district()), "name", "District", "type", "DISTRICT", "parentId", region.villageA(), "expectedVersion", 0, "reason", "Attempt cycle"), 409);
        assertNull(jdbc.queryForObject("SELECT parent_id FROM geographical_units WHERE id = ?", UUID.class, region.district()));
        send(patch("/api/v1/geographical-units/" + region.villageA()), root,
                Map.of("code", geoCode(region.villageA()), "name", "Village", "type", "BLOCK", "parentId", region.blockA(), "expectedVersion", 0, "reason", "Wrong type"), 409);
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("UPDATE geographical_units SET parent_id = ? WHERE id = ?", region.villageA(), region.district()));
    }

    @Test void groupRelocationNeedsGlobalAssignmentAuthorityAndChangesAreaVisibility() throws Exception {
        Region region = region(); UUID group = group(region.villageA(), "Move group");
        Actor scoped = actor(new Grant(Set.of(Permission.GROUP_VIEW, Permission.GROUP_UPDATE), "GEOGRAPHY", region.blockA(), true));
        var request = Map.of("code", groupCode(group), "name", "Move group", "villageId", region.villageB(), "expectedVersion", 0, "reason", "Geography relocation");
        send(patch("/api/v1/groups/" + group), scoped.session(), request, 403);
        send(patch("/api/v1/groups/" + group), root, request, 200);
        mvc.perform(get("/api/v1/groups/" + group).secure(true).session(scoped.session())).andExpect(status().isNotFound());
    }

    @Test void statusChangesDoNotInventClosureAndInactiveGroupsRejectEnrollment() throws Exception {
        Region region = region(); UUID group = group(region.villageA(), "Lifecycle");
        send(post("/api/v1/groups/" + group + "/status-changes"), root,
                Map.of("status", "CLOSED", "expectedVersion", 0, "reason", "No obligations policy"), 409);
        send(post("/api/v1/groups/" + group + "/status-changes"), root,
                Map.of("status", "INACTIVE", "expectedVersion", 0, "reason", "Pause enrollment"), 200);
        send(post("/api/v1/groups/" + group + "/members"), root,
                Map.of("name", "New person", "startDate", today.toString(), "reason", "Attempt enrollment"), 409);
    }

    @Test void auditFailureRollsBackThePersonAndMembershipTogether() throws Exception {
        Region region = region(); UUID group = group(region.villageA(), "Atomic registration");
        long before = jdbc.queryForObject("SELECT count(*) FROM members", Long.class);
        jdbc.execute("CREATE FUNCTION test_reject_member_audit() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN IF NEW.action = 'MEMBER_REGISTERED' THEN RAISE EXCEPTION 'injected failure'; END IF; RETURN NEW; END; $$");
        jdbc.execute("CREATE TRIGGER test_member_audit BEFORE INSERT ON audit_logs FOR EACH ROW EXECUTE FUNCTION test_reject_member_audit()");
        try {
            send(post("/api/v1/groups/" + group + "/members"), root,
                    Map.of("name", "Rollback person", "startDate", today.toString(), "reason", "Rollback test"), 500);
            assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM members", Long.class));
            assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM group_memberships WHERE group_id = ?", Integer.class, group));
        } finally { jdbc.execute("DROP TRIGGER test_member_audit ON audit_logs"); jdbc.execute("DROP FUNCTION test_reject_member_audit()"); }
    }

    @Test void scopedWritersCannotRegisterContactsWithoutTheContactPermission() throws Exception {
        Region region = region(); UUID group = group(region.villageA(), "Data entry");
        Actor writer = actor(new Grant(Set.of(Permission.MEMBER_CREATE, Permission.MEMBER_VIEW), "GROUP", group, false));
        send(post("/api/v1/groups/" + group + "/members"), writer.session(),
                Map.of("name", "No contact authority", "mobile", "9000033333", "startDate", today.toString(), "reason", "Contact attempt"), 404);
        send(post("/api/v1/groups/" + group + "/members"), writer.session(),
                Map.of("name", "Permitted person", "startDate", today.toString(), "reason", "Basic registration"), 201);
    }

    @Test void versionsValidationAndMassAssignmentAreEnforced() throws Exception {
        Region region = region(); UUID group = group(region.villageA(), "Versions");
        send(patch("/api/v1/groups/" + group), root,
                Map.of("code", groupCode(group), "name", "Stale", "villageId", region.villageA(), "expectedVersion", 9, "reason", "Stale edit"), 409);
        send(post("/api/v1/groups"), root,
                Map.of("code", "FORGED", "name", "Attempt state injection", "villageId", region.villageA(), "status", "ACTIVE", "reason", "Injection"), 400);
        mvc.perform(get("/api/v1/groups?size=101").secure(true).session(root)).andExpect(status().isBadRequest());
    }

    @Test void permittedProfileAndContactEditsAreVersionedWithoutLeakingContactsIntoAudit() throws Exception {
        Region region = region(); UUID group = group(region.villageA(), "Editable profile");
        Enrollment member = enroll(group, "Original name", "9000044444", today.minusDays(3), null);
        Actor editor = actor(new Grant(Set.of(Permission.MEMBER_VIEW, Permission.MEMBER_UPDATE, Permission.MEMBER_CONTACT_VIEW), "GROUP", group, false));
        send(patch("/api/v1/members/" + member.member()), editor.session(),
                Map.of("name", "திருத்தப்பட்ட பெயர்", "status", "ACTIVE", "expectedVersion", 0, "reason", "Name correction"), 204);
        send(put("/api/v1/members/" + member.member() + "/contacts"), editor.session(),
                Map.of("mobile", "9000055555", "expectedVersion", 1, "reason", "Contact correction"), 204);
        mvc.perform(get("/api/v1/members/" + member.member()).secure(true).session(editor.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.version").value(2)).andExpect(jsonPath("$.contacts.mobile").value("9000055555"));
        String changes = jdbc.queryForObject("SELECT safe_changes::text FROM audit_logs WHERE action = 'MEMBER_CONTACTS_UPDATED' AND entity_id = ?", String.class, member.member());
        assertFalse(changes.contains("9000055555"));
        assertFalse(changes.contains("9000044444"));
        send(patch("/api/v1/members/" + member.member()), editor.session(),
                Map.of("name", "Stale", "status", "ACTIVE", "expectedVersion", 0, "reason", "Stale edit"), 409);
        send(patch("/api/v1/members/" + member.member()), editor.session(),
                Map.of("name", "Still current", "status", "EXITED", "expectedVersion", 2, "reason", "Cannot hide active enrollment"), 409);
    }

    @Test void groupProfileUpdatesAndActivationKeepTheirOwnLifecycle() throws Exception {
        Region region = region(); UUID group = group(region.villageA(), "Original");
        send(patch("/api/v1/groups/" + group), root,
                Map.of("code", groupCode(group), "name", "Corrected name", "villageId", region.villageA(), "expectedVersion", 0, "reason", "Correct profile"), 200);
        send(post("/api/v1/groups/" + group + "/status-changes"), root,
                Map.of("status", "ACTIVE", "expectedVersion", 1, "reason", "Activate group"), 200);
        mvc.perform(get("/api/v1/groups/" + group).secure(true).session(root)).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Corrected name")).andExpect(jsonPath("$.status").value("ACTIVE"));
        send(patch("/api/v1/groups/" + group), root,
                Map.of("code", groupCode(group), "name", "Invalid future formation", "villageId", region.villageA(),
                        "formationDate", today.plusDays(1).toString(), "expectedVersion", 2, "reason", "Invalid date"), 400);
    }

    @Test void assignedStaffAreDerivedFromDatedScopesWithoutAccountContacts() throws Exception {
        Region region = region(); UUID a = group(region.villageA(), "A"); UUID b = group(region.villageB(), "B");
        Actor staff = actor(new Grant(Set.of(Permission.GROUP_VIEW), "GROUP", a, false));
        UUID assignment = UUID.randomUUID(); Timestamp from = Timestamp.from(Instant.now().minusSeconds(60));
        jdbc.update("INSERT INTO user_roles(id, user_id, role_id, valid_from, granted_by) VALUES (?, ?, ?, ?, ?)",
                assignment, staff.id(), UUID.fromString("00000000-0000-0000-0000-000000000004"), from, rootId);
        jdbc.update("INSERT INTO user_geography_assignments(id, user_role_id, geographical_unit_id, include_descendants, valid_from, granted_by) VALUES (?, ?, ?, TRUE, ?, ?)",
                UUID.randomUUID(), assignment, region.blockA(), from, rootId);
        var result = mvc.perform(get("/api/v1/groups/" + a + "/staff").secure(true).session(staff.session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.items[0].userId").value(staff.id().toString())).andExpect(jsonPath("$.items[0].roleCode").value("CO")).andReturn();
        assertFalse(body(result).contains(staff.login()));
        mvc.perform(get("/api/v1/groups/" + b + "/staff").secure(true).session(staff.session())).andExpect(status().isNotFound());
    }

    private Region region() throws Exception {
        UUID district = geo("DISTRICT", null); UUID a = geo("BLOCK", district); UUID b = geo("BLOCK", district);
        return new Region(district, a, geo("VILLAGE", a), b, geo("VILLAGE", b));
    }
    private UUID geo(String type, UUID parent) throws Exception {
        var fields = new HashMap<String, Object>(); fields.put("code", "G" + UUID.randomUUID().toString().replace("-", ""));
        fields.put("name", type); fields.put("type", type); fields.put("reason", "Create reference geography");
        if (parent != null) { fields.put("parentId", parent); }
        return UUID.fromString(field(send(post("/api/v1/geographical-units"), root, fields, 201), "$.id"));
    }
    private UUID group(UUID village, String name) throws Exception {
        return UUID.fromString(field(send(post("/api/v1/groups"), root,
                Map.of("code", "S" + UUID.randomUUID().toString().replace("-", ""), "name", name, "villageId", village,
                        "formationDate", today.minusMonths(1).toString(), "reason", "Register SHG group"), 201), "$.id"));
    }
    private Enrollment enroll(UUID group, String name, String mobile, LocalDate start, LocalDate end) throws Exception {
        var fields = new HashMap<String, Object>(); fields.put("name", name); fields.put("startDate", start.toString()); fields.put("reason", "Register person and membership");
        if (mobile != null) { fields.put("mobile", mobile); } if (end != null) { fields.put("endDate", end.toString()); }
        var result = send(post("/api/v1/groups/" + group + "/members"), root, fields, 201);
        return new Enrollment(UUID.fromString(field(result, "$.memberId")), UUID.fromString(field(result, "$.membershipId")));
    }
    private Actor actor(Grant... grants) throws Exception {
        UUID id = UUID.randomUUID(); String login = "actor-" + id;
        jdbc.update("INSERT INTO users(id, login_normalized, password_hash, active, must_change_password) VALUES (?, ?, ?, TRUE, FALSE)", id, login, encoded);
        for (Grant grant : grants) {
            UUID role = UUID.randomUUID(), assignment = UUID.randomUUID();
            jdbc.update("INSERT INTO roles(id, code, display_name) VALUES (?, ?, 'Scoped test role')", role, "R_" + role.toString().replace("-", ""));
            for (Permission permission : grant.permissions()) { jdbc.update("INSERT INTO role_permissions(role_id, permission_code) VALUES (?, ?)", role, permission.name()); }
            Timestamp from = Timestamp.from(Instant.now().minusSeconds(60));
            jdbc.update("INSERT INTO user_roles(id, user_id, role_id, valid_from, granted_by) VALUES (?, ?, ?, ?, ?)", assignment, id, role, from, rootId);
            switch (grant.scope()) {
                case "GROUP" -> jdbc.update("INSERT INTO user_group_assignments(id, user_role_id, group_id, valid_from, granted_by) VALUES (?, ?, ?, ?, ?)", UUID.randomUUID(), assignment, grant.target(), from, rootId);
                case "GEOGRAPHY" -> jdbc.update("INSERT INTO user_geography_assignments(id, user_role_id, geographical_unit_id, include_descendants, valid_from, granted_by) VALUES (?, ?, ?, ?, ?, ?)", UUID.randomUUID(), assignment, grant.target(), grant.descendants(), from, rootId);
                case "ORGANIZATION" -> jdbc.update("INSERT INTO user_organization_assignments(id, user_role_id, valid_from, granted_by) VALUES (?, ?, ?, ?)", UUID.randomUUID(), assignment, from, rootId);
                default -> throw new IllegalArgumentException("Unknown fixture scope");
            }
        }
        return new Actor(id, login, login(login, PASSWORD));
    }
    private int rawJoin(UUID group, MockHttpSession session, String token, String payload) throws Exception {
        return mvc.perform(post("/api/v1/groups/" + group + "/memberships").secure(true).session(session)
                .header("X-CSRF-TOKEN", token).contentType("application/json").content(payload)).andReturn().getResponse().getStatus();
    }
    private MockHttpSession login(String login, String password) throws Exception {
        var session = new MockHttpSession(); send(post("/api/v1/auth/login"), session, Map.of("login", login, "password", password), 200); return session;
    }
    private String csrf(MockHttpSession session) throws Exception {
        return field(mvc.perform(get("/api/v1/auth/csrf").secure(true).session(session)).andExpect(status().isOk()).andReturn(), "$.token");
    }
    private MvcResult send(MockHttpServletRequestBuilder request, MockHttpSession session, Object payload, int expected) throws Exception {
        return mvc.perform(request.secure(true).session(session).with(r -> { r.setRequestedSessionId(session.getId()); r.setRequestedSessionIdValid(true); return r; })
                .header("X-CSRF-TOKEN", csrf(session)).contentType("application/json").content(json.writeValueAsString(payload)))
                .andExpect(status().is(expected)).andReturn();
    }
    private String body(MvcResult result) throws Exception { return result.getResponse().getContentAsString(StandardCharsets.UTF_8); }
    private String field(MvcResult result, String path) throws Exception { return JsonPath.read(body(result), path); }
    private String geoCode(UUID id) { return jdbc.queryForObject("SELECT code FROM geographical_units WHERE id = ?", String.class, id); }
    private String groupCode(UUID id) { return jdbc.queryForObject("SELECT code FROM shg_groups WHERE id = ?", String.class, id); }
}
