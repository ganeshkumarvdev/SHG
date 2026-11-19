package org.shg.groups.repository;

import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.groups.api.GroupResponse;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class GroupQueries {
    private static final RowMapper<GroupResponse> ROW = (rs, row) -> new GroupResponse(rs.getObject("id", UUID.class),
            rs.getString("code"), rs.getString("name"), rs.getString("registration_reference"),
            rs.getObject("formation_date", LocalDate.class), rs.getObject("village_id", UUID.class), rs.getString("status"), rs.getLong("version"));
    private final NamedParameterJdbcTemplate jdbc;
    public GroupQueries(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
    public PageResponse<GroupResponse> list(Context context, String search, int page, int size) {
        String pattern = "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        var parameters = context.parameters().addValue("permission", "GROUP_VIEW").addValue("search", pattern)
                .addValue("size", size).addValue("offset", (long) page * size);
        String from = " FROM shg_groups g WHERE " + ScopeSql.group("g", "permission")
                + " AND (lower(g.name) LIKE :search OR lower(g.code) LIKE :search)";
        var items = jdbc.query(ScopeSql.TREE + "SELECT g.*" + from + " ORDER BY g.code, g.id LIMIT :size OFFSET :offset", parameters, ROW);
        return new PageResponse<>(items, page, size, jdbc.queryForObject(ScopeSql.TREE + "SELECT count(*)" + from, parameters, Long.class));
    }
    public GroupResponse get(Context context, UUID id) {
        return jdbc.query(ScopeSql.TREE + "SELECT g.* FROM shg_groups g WHERE g.id = :id AND " + ScopeSql.group("g", "permission"),
                context.parameters().addValue("id", id).addValue("permission", "GROUP_VIEW"), ROW)
                .stream().findFirst().orElseThrow(ApiException::missing);
    }
    public void require(Context context, UUID id, Permission permission) {
        Boolean allowed = jdbc.queryForObject(ScopeSql.TREE + "SELECT EXISTS(SELECT 1 FROM shg_groups g WHERE g.id = :id AND "
                + ScopeSql.group("g", "permission") + ")", context.parameters().addValue("id", id)
                .addValue("permission", permission.name()), Boolean.class);
        if (!Boolean.TRUE.equals(allowed)) { throw ApiException.missing(); }
    }
}
