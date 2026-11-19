package org.shg.banking.repository;

import java.util.UUID;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.banking.api.BankResponse;
import org.shg.banking.api.BranchResponse;
import org.shg.shared.api.PageResponse;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class BankQueries {
    private final NamedParameterJdbcTemplate jdbc;
    public BankQueries(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
    public boolean hasLoanReferenceAccess(Context context) {
        return Boolean.TRUE.equals(jdbc.queryForObject(ScopeSql.TREE + "SELECT EXISTS(SELECT 1 FROM shg_groups g WHERE ("
                        + ScopeSql.group("g", "view") + " OR " + ScopeSql.group("g", "create") + " OR "
                        + ScopeSql.group("g", "update") + " OR " + ScopeSql.group("g", "schedule") + "))",
                context.parameters().addValue("view", "LOAN_VIEW").addValue("create", "LOAN_CREATE")
                        .addValue("update", "LOAN_UPDATE").addValue("schedule", "LOAN_SCHEDULE_MANAGE"), Boolean.class));
    }
    public PageResponse<BankResponse> banks(Context context, boolean inactive, int page, int size) {
        var values = context.parameters().addValue("inactive", inactive).addValue("size", size).addValue("offset", (long) page * size);
        String from = " FROM banks WHERE (:inactive OR active)";
        var items = jdbc.query("SELECT *" + from + " ORDER BY code, id LIMIT :size OFFSET :offset", values,
                (rs, row) -> new BankResponse(rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"), rs.getBoolean("active"), rs.getLong("version")));
        return new PageResponse<>(items, page, size, jdbc.queryForObject("SELECT count(*)" + from, values, Long.class));
    }
    public PageResponse<BranchResponse> branches(Context context, UUID bankId, boolean inactive, int page, int size) {
        var values = context.parameters().addValue("bank", bankId).addValue("inactive", inactive).addValue("size", size).addValue("offset", (long) page * size);
        String from = " FROM bank_branches b JOIN banks bank ON bank.id = b.bank_id WHERE b.bank_id = :bank AND (:inactive OR (b.active AND bank.active))";
        var items = jdbc.query("SELECT b.*" + from + " ORDER BY b.code, b.id LIMIT :size OFFSET :offset", values,
                (rs, row) -> new BranchResponse(rs.getObject("id", UUID.class), rs.getObject("bank_id", UUID.class),
                        rs.getString("code"), rs.getString("name"), rs.getString("routing_reference"), rs.getString("address"),
                        rs.getBoolean("active"), rs.getLong("version")));
        return new PageResponse<>(items, page, size, jdbc.queryForObject("SELECT count(*)" + from, values, Long.class));
    }
}
