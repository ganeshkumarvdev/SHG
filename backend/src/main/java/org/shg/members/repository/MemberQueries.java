package org.shg.members.repository;

import java.time.LocalDate;
import java.util.Locale;
import java.util.UUID;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.members.api.MemberResponse;
import org.shg.members.api.MemberResponse.Contacts;
import org.shg.members.api.MembershipResponse;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class MemberQueries {
    private final NamedParameterJdbcTemplate jdbc;
    public MemberQueries(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
    private static final String VISIBLE = "EXISTS(SELECT 1 FROM group_memberships gm JOIN shg_groups g ON g.id = gm.group_id "
            + "WHERE gm.member_id = m.id AND " + ScopeSql.group("g", "viewPermission") + ")";
    private static final String CONTACTS = "EXISTS(SELECT 1 FROM group_memberships cm JOIN shg_groups cg ON cg.id = cm.group_id "
            + "WHERE cm.member_id = m.id AND cm.start_date <= :today AND (cm.end_date IS NULL OR cm.end_date > :today) AND "
            + ScopeSql.group("cg", "viewPermission") + " AND " + ScopeSql.group("cg", "contactPermission") + ")";
    private static final String FIELDS = "m.id, m.name, m.status, m.version, " + CONTACTS + " AS contacts_visible, "
            + "CASE WHEN " + CONTACTS + " THEN m.mobile END AS mobile, "
            + "CASE WHEN " + CONTACTS + " THEN m.alternate_mobile END AS alternate_mobile, "
            + "CASE WHEN " + CONTACTS + " THEN m.address END AS address, "
            + "CASE WHEN " + CONTACTS + " THEN m.village_id END AS village_id";
    private static final RowMapper<MemberResponse> ROW = (rs, row) -> {
        boolean visible = rs.getBoolean("contacts_visible");
        return new MemberResponse(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("status"), rs.getLong("version"),
                visible, visible ? new Contacts(rs.getString("mobile"), rs.getString("alternate_mobile"),
                rs.getString("address"), rs.getObject("village_id", UUID.class)) : null);
    };
    private org.springframework.jdbc.core.namedparam.MapSqlParameterSource parameters(Context context) {
        return context.parameters().addValue("viewPermission", "MEMBER_VIEW").addValue("contactPermission", "MEMBER_CONTACT_VIEW");
    }
    public PageResponse<MemberResponse> list(Context context, UUID groupId, String search, int page, int size) {
        String pattern = "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        var values = parameters(context).addValue("groupId", groupId).addValue("search", pattern)
                .addValue("size", size).addValue("offset", (long) page * size);
        String where = " FROM members m WHERE " + VISIBLE + " AND lower(m.name) LIKE :search "
                + "AND (CAST(:groupId AS uuid) IS NULL OR EXISTS(SELECT 1 FROM group_memberships fm JOIN shg_groups fg ON fg.id = fm.group_id "
                + "WHERE fm.member_id = m.id AND fm.group_id = :groupId AND " + ScopeSql.group("fg", "viewPermission") + "))";
        var items = jdbc.query(ScopeSql.TREE + "SELECT " + FIELDS + where + " ORDER BY m.name, m.id LIMIT :size OFFSET :offset", values, ROW);
        return new PageResponse<>(items, page, size, jdbc.queryForObject(ScopeSql.TREE + "SELECT count(*)" + where, values, Long.class));
    }
    public MemberResponse get(Context context, UUID id) {
        return jdbc.query(ScopeSql.TREE + "SELECT " + FIELDS + " FROM members m WHERE m.id = :id AND " + VISIBLE,
                parameters(context).addValue("id", id), ROW).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public void requireAllContexts(Context context, UUID id, String permission) {
        get(context, id);
        Boolean denied = jdbc.queryForObject(ScopeSql.TREE + "SELECT EXISTS(SELECT 1 FROM group_memberships wm JOIN shg_groups g ON g.id = wm.group_id "
                        + "WHERE wm.member_id = :id AND NOT " + ScopeSql.group("g", "writePermission") + ")",
                parameters(context).addValue("id", id).addValue("writePermission", permission), Boolean.class);
        if (Boolean.TRUE.equals(denied)) { throw ApiException.denied(); }
    }
    public PageResponse<MembershipResponse> memberships(Context context, UUID memberId, UUID groupId, int page, int size) {
        var values = parameters(context).addValue("memberId", memberId).addValue("groupId", groupId)
                .addValue("size", size).addValue("offset", (long) page * size);
        String where = " FROM group_memberships gm JOIN shg_groups g ON g.id = gm.group_id WHERE "
                + ScopeSql.group("g", "viewPermission")
                + " AND (CAST(:memberId AS uuid) IS NULL OR gm.member_id = :memberId)"
                + " AND (CAST(:groupId AS uuid) IS NULL OR gm.group_id = :groupId)";
        var items = jdbc.query(ScopeSql.TREE + "SELECT gm.*" + where + " ORDER BY gm.start_date, gm.id LIMIT :size OFFSET :offset", values,
                (rs, row) -> {
                    LocalDate start = rs.getObject("start_date", LocalDate.class);
                    LocalDate end = rs.getObject("end_date", LocalDate.class);
                    String state = end != null && !end.isAfter(context.today()) ? "EXITED" : start.isAfter(context.today()) ? "UPCOMING" : "CURRENT";
                    return new MembershipResponse(rs.getObject("id", UUID.class), rs.getObject("member_id", UUID.class),
                            rs.getObject("group_id", UUID.class), start, end, state, rs.getLong("version"));
                });
        return new PageResponse<>(items, page, size, jdbc.queryForObject(ScopeSql.TREE + "SELECT count(*)" + where, values, Long.class));
    }
    public boolean overlaps(UUID member, UUID group, LocalDate start, LocalDate end, boolean otherGroups) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM group_memberships WHERE member_id = :member AND group_id "
                + (otherGroups ? "<>" : "=") + " :group AND daterange(start_date,end_date,'[)') && daterange(CAST(:start AS date),CAST(:end AS date),'[)'))",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("member", member).addValue("group", group)
                        .addValue("start", start).addValue("end", end), Boolean.class));
    }
    public boolean hasPresentOrFutureMembership(UUID member, LocalDate today) {
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM group_memberships WHERE member_id = :member AND (end_date IS NULL OR end_date > :today))",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("member", member).addValue("today", today), Boolean.class));
    }
}
