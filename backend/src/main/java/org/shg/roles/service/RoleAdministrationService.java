package org.shg.roles.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.Map;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class RoleAdministrationService {
    public enum ScopeKind { ORGANIZATION, GROUP, GEOGRAPHY }
    public record RoleResponse(UUID id, String code, String name, boolean enabled, long version, List<String> permissions) { }
    public record AssignmentResponse(UUID id, UUID roleId, Instant validFrom, Instant validTo) { }
    public record ScopeView(ScopeKind scopeKind, UUID scopeId, boolean includeDescendants, Instant validFrom, Instant validTo) { }
    public record AssignmentView(UUID id, UUID roleId, String roleCode, Instant validFrom, Instant validTo,
                                 Instant revokedAt, List<ScopeView> scopes) { }
    public record RolePage(List<RoleResponse> items, int page, int size, long totalElements) { }
    public record AssignmentPage(List<AssignmentView> items, int page, int size, long totalElements) { }
    private final JdbcTemplate jdbc;
    private final AdministrationGuard guard;
    private final AuditWriter audit;
    private final Clock clock;
    public RoleAdministrationService(JdbcTemplate jdbc, AdministrationGuard guard, AuditWriter audit, Clock clock) {
        this.jdbc = jdbc; this.guard = guard; this.audit = audit; this.clock = clock;
    }

    @Transactional(readOnly = true)
    public RolePage roles(int page, int size) {
        guard.require("ROLE_MANAGE", false);
        var items = jdbc.query("SELECT id FROM roles ORDER BY code, id LIMIT ? OFFSET ?",
                (rs, row) -> role(rs.getObject(1, UUID.class)), size, (long) page * size);
        return new RolePage(items, page, size, jdbc.queryForObject("SELECT count(*) FROM roles", Long.class));
    }
    @Transactional(readOnly = true)
    public List<String> permissions() {
        guard.require("ROLE_MANAGE", false);
        return jdbc.queryForList("SELECT code FROM permissions ORDER BY code", String.class);
    }
    @Transactional(readOnly = true)
    public RoleResponse get(UUID id) { guard.require("ROLE_MANAGE", false); return role(id); }
    public RoleResponse create(String code, String name, String reason) {
        var actor = guard.require("ROLE_MANAGE", true);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO roles(id, code, display_name) VALUES (?, ?, ?)", id, code, name);
        audit.append(actor.userId(), "ROLE_CREATED", "ROLE", id, reason);
        return role(id);
    }
    public RoleResponse replacePermissions(UUID id, Set<Permission> requested, long expectedVersion, String reason) {
        var actor = guard.require("ROLE_MANAGE", true);
        forbidOwnRole(actor.userId(), id);
        var before = role(id);
        if (before.version() != expectedVersion) { throw ApiException.conflict(); }
        Set<String> ceiling = guard.organizationPermissions(actor.userId());
        if (!requested.stream().allMatch(permission -> ceiling.contains(permission.name()))) { throw ApiException.denied(); }
        jdbc.update("DELETE FROM role_permissions WHERE role_id = ?", id);
        requested.forEach(permission -> jdbc.update("INSERT INTO role_permissions(role_id, permission_code) VALUES (?, ?)", id, permission.name()));
        jdbc.update("UPDATE roles SET version = version + 1 WHERE id = ?", id);
        revokeRoleSessions(id);
        guard.protectLastAdministrator();
        audit.appendChange(actor.userId(), "ROLE_PERMISSIONS_CHANGED", "ROLE", id, reason,
                Map.of("beforePermissions", before.permissions(), "afterPermissions", requested.stream().map(Enum::name).sorted().toList()));
        return role(id);
    }
    public RoleResponse update(UUID id, String name, boolean enabled, long expectedVersion, String reason) {
        var actor = guard.require("ROLE_MANAGE", true);
        forbidOwnRole(actor.userId(), id);
        var before = role(id);
        if (before.version() != expectedVersion) { throw ApiException.conflict(); }
        // Enabling an existing role can delegate permissions, so it has the same ceiling check.
        if (enabled && !guard.organizationPermissions(actor.userId()).containsAll(role(id).permissions())) { throw ApiException.denied(); }
        jdbc.update("UPDATE roles SET display_name = ?, enabled = ?, version = version + 1 WHERE id = ?", name, enabled, id);
        revokeRoleSessions(id);
        guard.protectLastAdministrator();
        audit.appendChange(actor.userId(), "ROLE_UPDATED", "ROLE", id, reason,
                Map.of("before", Map.of("name", before.name(), "enabled", before.enabled()),
                        "after", Map.of("name", name, "enabled", enabled)));
        return role(id);
    }
    public AssignmentResponse assign(UUID userId, UUID roleId, ScopeKind kind, UUID scopeId, boolean descendants,
                                     Instant validFrom, Instant validTo, String reason) {
        var actor = guard.require("ROLE_MANAGE", true);
        if (!guard.organizationPermissions(actor.userId()).contains("GROUP_ASSIGN") || actor.userId().equals(userId)) {
            throw ApiException.denied();
        }
        if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM users WHERE id = ?)", Boolean.class, userId))) {
            throw ApiException.missing();
        }
        var role = role(roleId);
        if (!role.enabled() || !guard.organizationPermissions(actor.userId()).containsAll(role.permissions())) { throw ApiException.denied(); }
        if (role.code().equals("SHG_MEMBER")) { throw new ApiException(409, "MEMBER_LOGIN_DEFERRED", "Member access is not enabled."); }
        if (role.code().equals("SHG_LEADER") && kind != ScopeKind.GROUP) { throw ApiException.denied(); }
        if (Set.of("CO", "ASSISTANT", "CRP").contains(role.code()) && kind == ScopeKind.ORGANIZATION) { throw ApiException.denied(); }
        Instant now = clock.instant();
        Instant start = validFrom == null ? now : validFrom;
        if (start.isBefore(now) || (validTo != null && !validTo.isAfter(start))
                || (kind == ScopeKind.ORGANIZATION && (scopeId != null || descendants))
                || (kind != ScopeKind.ORGANIZATION && scopeId == null)
                || (kind == ScopeKind.GROUP && descendants)) {
            throw new IllegalArgumentException("Invalid scope or assignment validity");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO user_roles(id, user_id, role_id, valid_from, valid_to, granted_by) VALUES (?, ?, ?, ?, ?, ?)",
                id, userId, roleId, Timestamp.from(start), timestamp(validTo), actor.userId());
        switch (kind) {
            case ORGANIZATION -> jdbc.update("INSERT INTO user_organization_assignments(id, user_role_id, valid_from, valid_to, granted_by) VALUES (?, ?, ?, ?, ?)",
                    UUID.randomUUID(), id, Timestamp.from(start), timestamp(validTo), actor.userId());
            case GROUP -> jdbc.update("INSERT INTO user_group_assignments(id, user_role_id, group_id, valid_from, valid_to, granted_by) VALUES (?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), id, scopeId, Timestamp.from(start), timestamp(validTo), actor.userId());
            case GEOGRAPHY -> jdbc.update("INSERT INTO user_geography_assignments(id, user_role_id, geographical_unit_id, include_descendants, valid_from, valid_to, granted_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), id, scopeId, descendants, Timestamp.from(start), timestamp(validTo), actor.userId());
        }
        revokeUserSessions(userId);
        var changes = new java.util.LinkedHashMap<String, Object>();
        changes.put("userId", userId); changes.put("roleId", roleId); changes.put("scopeKind", kind.name());
        changes.put("scopeId", scopeId); changes.put("includeDescendants", descendants);
        changes.put("validFrom", start.toString()); changes.put("validTo", validTo == null ? null : validTo.toString());
        audit.appendChange(actor.userId(), "ROLE_ASSIGNED", "USER_ROLE", id, reason, changes);
        return new AssignmentResponse(id, roleId, start, validTo);
    }
    @Transactional(readOnly = true)
    public AssignmentPage assignments(UUID userId, int page, int size) {
        guard.require("ROLE_MANAGE", false);
        var items = jdbc.query("""
                SELECT ur.id, ur.role_id, r.code, ur.valid_from, ur.valid_to, ur.revoked_at
                  FROM user_roles ur JOIN roles r ON r.id = ur.role_id WHERE ur.user_id = ? ORDER BY ur.valid_from, ur.id LIMIT ? OFFSET ?
                """, (rs, row) -> new AssignmentView(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getString(3), rs.getTimestamp(4).toInstant(), instant(rs.getTimestamp(5)), instant(rs.getTimestamp(6)),
                scopes(rs.getObject(1, UUID.class))), userId, size, (long) page * size);
        return new AssignmentPage(items, page, size,
                jdbc.queryForObject("SELECT count(*) FROM user_roles WHERE user_id = ?", Long.class, userId));
    }
    public void revoke(UUID userId, UUID assignmentId, String reason) {
        var actor = guard.require("ROLE_MANAGE", true);
        if (!guard.organizationPermissions(actor.userId()).contains("GROUP_ASSIGN") || actor.userId().equals(userId)) { throw ApiException.denied(); }
        guard.requireUserDelegationCeiling(actor.userId(), userId);
        int changed = jdbc.update("UPDATE user_roles SET revoked_at = ? WHERE id = ? AND user_id = ? AND revoked_at IS NULL",
                Timestamp.from(clock.instant()), assignmentId, userId);
        if (changed != 1) { throw ApiException.conflict(); }
        revokeUserSessions(userId);
        guard.protectLastAdministrator();
        audit.appendChange(actor.userId(), "ROLE_REVOKED", "USER_ROLE", assignmentId, reason,
                Map.of("userId", userId, "revokedAt", clock.instant().toString()));
    }
    private RoleResponse role(UUID id) {
        var values = jdbc.query("SELECT id, code, display_name, enabled, version FROM roles WHERE id = ?",
                (rs, row) -> new RoleResponse(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getLong(5),
                        jdbc.queryForList("SELECT permission_code FROM role_permissions WHERE role_id = ? ORDER BY permission_code", String.class, id)), id);
        return values.stream().findFirst().orElseThrow(ApiException::missing);
    }
    private List<ScopeView> scopes(UUID grantId) {
        return jdbc.query("""
                SELECT 'ORGANIZATION' AS kind, NULL::uuid AS target, FALSE AS descendants, valid_from, valid_to
                  FROM user_organization_assignments WHERE user_role_id = ?
                UNION ALL
                SELECT 'GROUP', group_id, FALSE, valid_from, valid_to FROM user_group_assignments WHERE user_role_id = ?
                UNION ALL
                SELECT 'GEOGRAPHY', geographical_unit_id, include_descendants, valid_from, valid_to
                  FROM user_geography_assignments WHERE user_role_id = ?
                ORDER BY kind, target NULLS FIRST
                """, (rs, row) -> new ScopeView(ScopeKind.valueOf(rs.getString(1)), rs.getObject(2, UUID.class),
                rs.getBoolean(3), rs.getTimestamp(4).toInstant(), instant(rs.getTimestamp(5))), grantId, grantId, grantId);
    }
    private void forbidOwnRole(UUID userId, UUID roleId) {
        Boolean own = jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM user_roles WHERE user_id = ? AND role_id = ? AND revoked_at IS NULL)",
                Boolean.class, userId, roleId);
        if (Boolean.TRUE.equals(own)) { throw ApiException.denied(); }
    }
    private void revokeRoleSessions(UUID roleId) {
        jdbc.update("UPDATE users SET authorization_version = authorization_version + 1, version = version + 1 WHERE id IN (SELECT user_id FROM user_roles WHERE role_id = ?)", roleId);
    }
    private void revokeUserSessions(UUID id) {
        jdbc.update("UPDATE users SET authorization_version = authorization_version + 1, version = version + 1 WHERE id = ?", id);
    }
    private static Timestamp timestamp(Instant value) { return value == null ? null : Timestamp.from(value); }
    private static Instant instant(Timestamp value) { return value == null ? null : value.toInstant(); }
}
