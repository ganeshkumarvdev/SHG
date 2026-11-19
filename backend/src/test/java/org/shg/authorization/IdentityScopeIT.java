package org.shg.authorization;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.sql.Timestamp;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.GroupAuthorizationService;
import org.shg.users.repository.UserAccountRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@Testcontainers
@Transactional
@Import(IdentityScopeIT.FixedTime.class)
class IdentityScopeIT {
    private static final Instant NOW = Instant.parse("2026-11-19T10:00:00Z");
    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FixedTime {
        @Bean
        @Primary
        Clock testClock() { return Clock.fixed(NOW, ZoneOffset.UTC); }
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired GroupAuthorizationService authorization;
    @Autowired UserAccountRepository accounts;

    private final UUID user = UUID.randomUUID();
    private final UUID block = UUID.randomUUID();
    private final UUID village = UUID.randomUUID();
    private final UUID groupA = UUID.randomUUID();
    private final UUID groupB = UUID.randomUUID();
    private final UUID readRole = UUID.randomUUID();
    private final UUID approvalRole = UUID.randomUUID();
    private final UUID adminRoleId = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private final UUID leaderRoleId = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @BeforeEach
    void fixture() {
        jdbc.update("INSERT INTO users(id, login_normalized, password_hash, active, must_change_password) VALUES (?, ?, ?, TRUE, FALSE)",
                user, "test-" + user, "{bcrypt}" + "x".repeat(60));
        jdbc.update("INSERT INTO geographical_units(id, unit_type, code, name) VALUES (?, 'BLOCK', ?, 'Block')",
                block, block.toString());
        jdbc.update("INSERT INTO geographical_units(id, parent_id, unit_type, code, name) VALUES (?, ?, 'VILLAGE', ?, 'Village')",
                village, block, village.toString());
        for (UUID group : new UUID[] {groupA, groupB}) {
            jdbc.update("INSERT INTO shg_groups(id, code, name, village_id) VALUES (?, ?, 'Test Group', ?)",
                    group, group.toString(), village);
        }
        jdbc.update("INSERT INTO role_permissions(role_id, permission_code) VALUES (?, 'GROUP_VIEW')", adminRoleId);
        jdbc.update("INSERT INTO role_permissions(role_id, permission_code) VALUES (?, 'REPAYMENT_APPROVE')", leaderRoleId);
        for (UUID[] grant : new UUID[][] {{readRole, adminRoleId}, {approvalRole, leaderRoleId}}) {
            jdbc.update("INSERT INTO user_roles(id, user_id, role_id, valid_from, granted_by) VALUES (?, ?, ?, ?, ?)",
                    grant[0], user, grant[1], Timestamp.from(NOW.minusSeconds(60)), user);
        }
        jdbc.update("INSERT INTO user_organization_assignments(id, user_role_id, valid_from, granted_by) VALUES (?, ?, ?, ?)",
                UUID.randomUUID(), readRole, Timestamp.from(NOW.minusSeconds(60)), user);
        jdbc.update("INSERT INTO user_group_assignments(id, user_role_id, group_id, valid_from, granted_by) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), approvalRole, groupB, Timestamp.from(NOW.minusSeconds(60)), user);
    }

    @Test
    void migratesAndValidatesUserMappingWithoutCreatingAccountsAutomatically() {
        assertEquals("UTC", jdbc.queryForObject("SHOW TIME ZONE", String.class));
        assertEquals("test-" + user, accounts.findById(user).orElseThrow().getLoginNormalized());
        assertEquals(6, jdbc.queryForObject("SELECT count(*) FROM roles", Integer.class));
        assertEquals(Permission.values().length, jdbc.queryForObject("SELECT count(*) FROM permissions", Integer.class));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM users", Integer.class));
    }

    @Test
    void globalReadRoleCannotExpandAnotherRolesApprovalScope() {
        assertTrue(authorization.canAccessGroup(user, Permission.GROUP_VIEW, groupA));
        assertTrue(authorization.canAccessGroup(user, Permission.REPAYMENT_APPROVE, groupB));
        assertFalse(authorization.canAccessGroup(user, Permission.REPAYMENT_APPROVE, groupA));
        assertFalse(authorization.canAccessGroup(user, Permission.GROUP_VIEW, UUID.randomUUID()));
    }

    @Test
    void disabledAccountLosesAccess() {
        jdbc.update("UPDATE users SET active = FALSE WHERE id = ?", user);
        assertFalse(authorization.canAccessGroup(user, Permission.GROUP_VIEW, groupA));
    }

    @Test
    void disabledRoleLosesAccess() {
        jdbc.update("UPDATE roles SET enabled = FALSE WHERE id = ?", adminRoleId);
        assertFalse(authorization.canAccessGroup(user, Permission.GROUP_VIEW, groupA));
    }

    @Test
    void scopeExpiryAppliesAtTheExactEndInstant() {
        jdbc.update("UPDATE user_group_assignments SET valid_to = ? WHERE user_role_id = ?", Timestamp.from(NOW), approvalRole);
        assertFalse(authorization.canAccessGroup(user, Permission.REPAYMENT_APPROVE, groupB));
    }

    @Test
    void geographyRequiresExplicitDescendantExpansion() {
        jdbc.update("DELETE FROM user_organization_assignments WHERE user_role_id = ?", readRole);
        jdbc.update("INSERT INTO user_geography_assignments(id, user_role_id, geographical_unit_id, valid_from, granted_by) VALUES (?, ?, ?, ?, ?)",
                UUID.randomUUID(), readRole, block, Timestamp.from(NOW.minusSeconds(60)), user);
        assertFalse(authorization.canAccessGroup(user, Permission.GROUP_VIEW, groupA));
        jdbc.update("UPDATE user_geography_assignments SET include_descendants = TRUE WHERE user_role_id = ?", readRole);
        assertTrue(authorization.canAccessGroup(user, Permission.GROUP_VIEW, groupA));
    }

    @Test
    void auditCannotBeUpdated() {
        UUID event = UUID.randomUUID();
        jdbc.update("INSERT INTO audit_logs(id, actor_id, action, entity_type, entity_id, reason) VALUES (?, ?, 'TEST', 'USER', ?, 'test evidence')",
                event, user, user);
        assertThrows(org.springframework.dao.DataAccessException.class,
                () -> jdbc.update("UPDATE audit_logs SET reason = 'changed' WHERE id = ?", event));
    }
}
