package org.shg.roles.contract;

import java.util.UUID;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.api.PageResponse;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

/** Group module authorizes GROUP_VIEW before calling this read-only operational projection. */
@Service
public class GroupStaffDirectory {
    public record Staff(UUID userId, String roleCode) { }
    private final NamedParameterJdbcTemplate jdbc;
    public GroupStaffDirectory(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
    public PageResponse<Staff> list(Context context, UUID groupId, int page, int size) {
        var values = context.parameters().addValue("groupId", groupId).addValue("size", size).addValue("offset", (long) page * size);
        String from = """
                FROM user_roles ur JOIN roles r ON r.id = ur.role_id AND r.enabled
                JOIN users u ON u.id = ur.user_id AND u.active JOIN shg_groups g ON g.id = :groupId
                WHERE r.code IN ('SHG_LEADER','CO','ASSISTANT','CRP') AND ur.revoked_at IS NULL
                  AND ur.valid_from <= :now AND (ur.valid_to IS NULL OR ur.valid_to > :now)
                  AND (EXISTS(SELECT 1 FROM user_group_assignments s WHERE s.user_role_id = ur.id AND s.group_id = g.id
                         AND s.valid_from <= :now AND (s.valid_to IS NULL OR s.valid_to > :now))
                    OR EXISTS(SELECT 1 FROM user_geography_assignments s WHERE s.user_role_id = ur.id
                         AND s.valid_from <= :now AND (s.valid_to IS NULL OR s.valid_to > :now)
                         AND (s.geographical_unit_id = g.village_id OR (s.include_descendants AND EXISTS(
                             SELECT 1 FROM geography_paths p WHERE p.ancestor_id = s.geographical_unit_id AND p.descendant_id = g.village_id)))))
                """;
        var items = jdbc.query(ScopeSql.TREE + "SELECT DISTINCT ur.user_id, r.code " + from
                        + " ORDER BY r.code, ur.user_id LIMIT :size OFFSET :offset", values,
                (rs, row) -> new Staff(rs.getObject("user_id", UUID.class), rs.getString("code")));
        Long total = jdbc.queryForObject(ScopeSql.TREE + "SELECT count(*) FROM (SELECT DISTINCT ur.user_id, r.code " + from + ") staff", values, Long.class);
        return new PageResponse<>(items, page, size, total);
    }
}
