package org.shg.authorization.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.shg.authorization.domain.GroupAccessPolicy;
import org.shg.authorization.domain.GroupAccessPolicy.Grant;
import org.shg.authorization.domain.Permission;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ScopeGrantRepository {
    private final NamedParameterJdbcTemplate jdbc;

    public ScopeGrantRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    public List<Grant> findGrants(UUID userId, Permission permission) {
        return jdbc.query("""
                WITH scopes AS (
                    SELECT user_role_id, 'ORGANIZATION' AS kind, NULL::uuid AS target_id,
                           FALSE AS include_descendants, valid_from, valid_to
                      FROM user_organization_assignments
                    UNION ALL
                    SELECT user_role_id, 'GROUP', group_id, FALSE, valid_from, valid_to
                      FROM user_group_assignments
                    UNION ALL
                    SELECT user_role_id, 'GEOGRAPHY', geographical_unit_id,
                           include_descendants, valid_from, valid_to
                      FROM user_geography_assignments
                )
                SELECT ur.id AS user_role_id, ur.valid_from AS role_from, ur.valid_to AS role_until,
                       s.kind, s.target_id, s.include_descendants,
                       s.valid_from AS scope_from, s.valid_to AS scope_until
                  FROM user_roles ur
                  JOIN roles r ON r.id = ur.role_id AND r.enabled
                  JOIN role_permissions rp ON rp.role_id = r.id
                  JOIN scopes s ON s.user_role_id = ur.id
                 WHERE ur.user_id = :userId AND ur.revoked_at IS NULL AND rp.permission_code = :permission
                """, Map.of("userId", userId, "permission", permission.name()), (rs, row) -> {
            UUID target = rs.getObject("target_id", UUID.class);
            GroupAccessPolicy.Scope scope = switch (rs.getString("kind")) {
                case "ORGANIZATION" -> new GroupAccessPolicy.Organization();
                case "GROUP" -> new GroupAccessPolicy.Group(target);
                case "GEOGRAPHY" -> new GroupAccessPolicy.Geography(target, rs.getBoolean("include_descendants"));
                default -> throw new IllegalStateException("Unsupported persisted scope type");
            };
            Timestamp roleUntil = rs.getTimestamp("role_until");
            Timestamp scopeUntil = rs.getTimestamp("scope_until");
            return new Grant(rs.getObject("user_role_id", UUID.class), permission,
                    rs.getTimestamp("role_from").toInstant(), instant(roleUntil),
                    rs.getTimestamp("scope_from").toInstant(), instant(scopeUntil), scope);
        });
    }

    private static Instant instant(Timestamp value) { return value == null ? null : value.toInstant(); }
}
