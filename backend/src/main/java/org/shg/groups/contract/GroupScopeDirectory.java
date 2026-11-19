package org.shg.groups.contract;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Trusted target metadata only; no group/member personal data is exposed here. */
@Service
@Transactional(readOnly = true)
public class GroupScopeDirectory {
    private final NamedParameterJdbcTemplate jdbc;

    public GroupScopeDirectory(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Optional<GroupScopeTarget> findTarget(UUID groupId) {
        var villages = jdbc.query("SELECT village_id FROM shg_groups WHERE id = :id", Map.of("id", groupId),
                (rs, row) -> rs.getObject("village_id", UUID.class));
        if (villages.isEmpty()) { return Optional.empty(); }
        UUID villageId = villages.get(0);
        var ancestors = jdbc.query("""
                WITH RECURSIVE ancestry AS (
                    SELECT id, parent_id, ARRAY[id] AS path FROM geographical_units WHERE id = :villageId
                    UNION ALL
                    SELECT parent.id, parent.parent_id, a.path || parent.id
                      FROM geographical_units parent JOIN ancestry a ON parent.id = a.parent_id
                     WHERE NOT parent.id = ANY(a.path)
                )
                SELECT id FROM ancestry
                """, Map.of("villageId", villageId), (rs, row) -> rs.getObject("id", UUID.class));
        return Optional.of(new GroupScopeTarget(groupId, villageId, new HashSet<>(ancestors)));
    }
}
