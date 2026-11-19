package org.shg.authorization.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.shg.shared.security.SessionIdentity;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdministrationGuard {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    public AdministrationGuard(JdbcTemplate jdbc, Clock clock) { this.jdbc = jdbc; this.clock = clock; }

    @Transactional(propagation = Propagation.MANDATORY)
    public SessionIdentity require(String permission, boolean mutation) {
        if (mutation) { lock(); }
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof SessionIdentity identity)) {
            throw new ApiException(401, "AUTHENTICATION_REQUIRED", "Authentication is required.");
        }
        Boolean valid = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM users WHERE id = ? AND active AND NOT must_change_password
                              AND authorization_version = ?)
                """, Boolean.class, identity.userId(), identity.authorizationVersion());
        if (!Boolean.TRUE.equals(valid) || !organizationPermissions(identity.userId()).contains(permission)) {
            throw ApiException.denied();
        }
        return identity;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void lock() { jdbc.queryForObject("SELECT id FROM security_policy_lock WHERE id = 1 FOR UPDATE", Integer.class); }

    public Set<String> organizationPermissions(UUID userId) {
        Timestamp now = Timestamp.from(clock.instant());
        return new HashSet<>(jdbc.queryForList("""
                SELECT DISTINCT rp.permission_code
                  FROM users u JOIN user_roles ur ON ur.user_id = u.id
                  JOIN roles r ON r.id = ur.role_id AND r.enabled
                  JOIN role_permissions rp ON rp.role_id = r.id
                  JOIN user_organization_assignments s ON s.user_role_id = ur.id
                 WHERE u.id = ? AND u.active AND ur.revoked_at IS NULL
                   AND ur.valid_from <= ? AND (ur.valid_to IS NULL OR ur.valid_to > ?)
                   AND s.valid_from <= ? AND (s.valid_to IS NULL OR s.valid_to > ?)
                """, String.class, userId, now, now, now, now));
    }

    public void requireUserDelegationCeiling(UUID actorId, UUID targetId) {
        var held = jdbc.queryForList("""
                SELECT DISTINCT rp.permission_code FROM user_roles ur
                  JOIN role_permissions rp ON rp.role_id = ur.role_id
                 WHERE ur.user_id = ? AND ur.revoked_at IS NULL
                """, String.class, targetId);
        if (!organizationPermissions(actorId).containsAll(held)) { throw ApiException.denied(); }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void protectLastAdministrator() {
        var ids = jdbc.queryForList("SELECT id FROM users WHERE active AND NOT must_change_password", UUID.class);
        if (ids.stream().noneMatch(id -> organizationPermissions(id).contains("ROLE_MANAGE"))) {
            throw new ApiException(409, "LAST_ADMINISTRATOR", "At least one active access administrator must remain.");
        }
    }
}
