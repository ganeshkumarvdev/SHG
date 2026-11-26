package org.shg.authorization.service;

import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class ReportAccessGuard {
    private final NamedParameterJdbcTemplate jdbc;
    public ReportAccessGuard(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    /** Capability gate only; every result query must also intersect scope per group. */
    public void require(Context context,String permission) {
        Boolean allowed=jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM user_roles ur JOIN roles r ON r.id=ur.role_id AND r.enabled
                JOIN role_permissions rp ON rp.role_id=r.id AND rp.permission_code=:permission
                WHERE ur.user_id=:actorId AND ur.revoked_at IS NULL AND ur.valid_from<=:now AND (ur.valid_to IS NULL OR ur.valid_to>:now)
                  AND (EXISTS(SELECT 1 FROM user_organization_assignments s WHERE s.user_role_id=ur.id AND s.valid_from<=:now AND (s.valid_to IS NULL OR s.valid_to>:now))
                    OR EXISTS(SELECT 1 FROM user_group_assignments s WHERE s.user_role_id=ur.id AND s.valid_from<=:now AND (s.valid_to IS NULL OR s.valid_to>:now))
                    OR EXISTS(SELECT 1 FROM user_geography_assignments s WHERE s.user_role_id=ur.id AND s.valid_from<=:now AND (s.valid_to IS NULL OR s.valid_to>:now))))
                """,context.parameters().addValue("permission",permission),Boolean.class);
        if(!Boolean.TRUE.equals(allowed)) { throw ApiException.denied(); }
    }
}
