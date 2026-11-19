package org.shg.audit.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.UUID;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Required mutations append audit inside their existing transaction; never a separate commit. */
@Service
public class AuditWriter {
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final JsonMapper json = JsonMapper.builder().build();
    public AuditWriter(JdbcTemplate jdbc, Clock clock) { this.jdbc = jdbc; this.clock = clock; }

    @Transactional(propagation = Propagation.MANDATORY)
    public void append(UUID actor, String action, String entityType, UUID entityId, String reason) {
        appendChange(actor, action, entityType, entityId, reason, Map.of());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void appendChange(UUID actor, String action, String entityType, UUID entityId, String reason, Map<String, ?> changes) {
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                INSERT INTO audit_logs(id, actor_id, action, entity_type, entity_id, reason, role_snapshot, scope_snapshot, safe_changes, occurred_at)
                VALUES (?, ?, ?, ?, ?, ?, COALESCE((
                    SELECT jsonb_agg(DISTINCT jsonb_build_object('roleId', r.id, 'code', r.code, 'permissions',
                        COALESCE((SELECT jsonb_agg(rp.permission_code) FROM role_permissions rp WHERE rp.role_id = r.id), '[]'::jsonb)))
                    FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                    WHERE ur.user_id = ? AND ur.revoked_at IS NULL AND r.enabled
                      AND ur.valid_from <= ? AND (ur.valid_to IS NULL OR ur.valid_to > ?)
                ), '[]'::jsonb), jsonb_build_object('userRoleGrantIds', COALESCE((
                    SELECT jsonb_agg(ur.id) FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                    WHERE ur.user_id = ? AND ur.revoked_at IS NULL AND r.enabled
                      AND ur.valid_from <= ? AND (ur.valid_to IS NULL OR ur.valid_to > ?)
                ), '[]'::jsonb)), ?::jsonb, ?)
                """, UUID.randomUUID(), actor, action, entityType, entityId, reason, actor, now, now,
                actor, now, now, json.writeValueAsString(changes), now);
    }
}
