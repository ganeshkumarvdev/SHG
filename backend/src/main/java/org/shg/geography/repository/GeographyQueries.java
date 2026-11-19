package org.shg.geography.repository;

import java.util.UUID;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.geography.api.GeographyResponse;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class GeographyQueries {
    private static final RowMapper<GeographyResponse> ROW = (rs, row) -> new GeographyResponse(
            rs.getObject("id", UUID.class), rs.getObject("parent_id", UUID.class), rs.getString("unit_type"),
            rs.getString("code"), rs.getString("name"), rs.getLong("version"));
    private final NamedParameterJdbcTemplate jdbc;
    public GeographyQueries(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
    public PageResponse<GeographyResponse> list(Context context, UUID parentId, int page, int size) {
        var parameters = context.parameters().addValue("parentId", parentId).addValue("size", size).addValue("offset", (long) page * size);
        String from = " FROM geographical_units u WHERE " + ScopeSql.geography("u")
                + " AND (CAST(:parentId AS uuid) IS NULL OR u.parent_id = :parentId)";
        var items = jdbc.query(ScopeSql.TREE + "SELECT u.*" + from + " ORDER BY u.code, u.id LIMIT :size OFFSET :offset", parameters, ROW);
        return new PageResponse<>(items, page, size, jdbc.queryForObject(ScopeSql.TREE + "SELECT count(*)" + from, parameters, Long.class));
    }
    public GeographyResponse get(Context context, UUID id) {
        return jdbc.query(ScopeSql.TREE + "SELECT u.* FROM geographical_units u WHERE u.id = :id AND " + ScopeSql.geography("u"),
                context.parameters().addValue("id", id), ROW).stream().findFirst().orElseThrow(ApiException::missing);
    }
}
