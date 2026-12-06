package org.shg.authorization.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Navigation hints only; resource authorization remains mandatory on every API. */
@Service
public class CurrentCapabilitiesService {
    public record Grant(String permission, String scopeKind, UUID scopeId, boolean includeDescendants, Instant validUntil) { }
    public record Capabilities(Instant asOf, List<Grant> grants) { }
    private final DataAccessGuard guard;
    private final NamedParameterJdbcTemplate jdbc;
    public CurrentCapabilitiesService(DataAccessGuard guard, NamedParameterJdbcTemplate jdbc) {
        this.guard = guard; this.jdbc = jdbc;
    }
    @Transactional
    public Capabilities current() {
        var context = guard.current(false);
        var grants = jdbc.query("""
                WITH scopes AS (
                    SELECT user_role_id, 'ORGANIZATION' AS kind, NULL::uuid AS target_id,
                           FALSE AS include_descendants, valid_from, valid_to FROM user_organization_assignments
                    UNION ALL
                    SELECT user_role_id, 'GROUP', group_id, FALSE, valid_from, valid_to FROM user_group_assignments
                    UNION ALL
                    SELECT user_role_id, 'GEOGRAPHY', geographical_unit_id, include_descendants,
                           valid_from, valid_to FROM user_geography_assignments
                )
                SELECT DISTINCT rp.permission_code, s.kind, s.target_id, s.include_descendants,
                       LEAST(ur.valid_to, s.valid_to) AS valid_until
                  FROM user_roles ur JOIN roles r ON r.id = ur.role_id AND r.enabled
                  JOIN role_permissions rp ON rp.role_id = r.id JOIN scopes s ON s.user_role_id = ur.id
                 WHERE ur.user_id = :actorId AND ur.revoked_at IS NULL
                   AND ur.valid_from <= :now AND (ur.valid_to IS NULL OR ur.valid_to > :now)
                   AND s.valid_from <= :now AND (s.valid_to IS NULL OR s.valid_to > :now)
                 ORDER BY rp.permission_code, s.kind, s.target_id
                """, context.parameters(), (rs, row) -> {
                    var until = rs.getTimestamp("valid_until");
                    return new Grant(rs.getString("permission_code"), rs.getString("kind"),
                            rs.getObject("target_id", UUID.class), rs.getBoolean("include_descendants"),
                            until == null ? null : until.toInstant());
                });
        return new Capabilities(context.now(), List.copyOf(grants));
    }
}
