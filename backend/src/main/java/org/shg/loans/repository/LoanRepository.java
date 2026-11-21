package org.shg.loans.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.UUID;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.domain.Permission;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.api.LoanResponse;
import org.shg.loans.api.LoanResponse.TermResponse;
import org.shg.loans.domain.BankTerms;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/** Explicit SQL keeps immutable snapshots append-only and scopes paging/counts in the database. */
@Repository
public class LoanRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public LoanRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
    private static final String FROM = " FROM shg_loans l JOIN shg_groups g ON g.id = l.group_id ";
    public UUID require(Context context, UUID id, Permission permission) {
        return jdbc.query(ScopeSql.TREE + "SELECT l.group_id" + FROM + "WHERE l.id = :id AND " + ScopeSql.group("g", "permission"),
                context.parameters().addValue("id", id).addValue("permission", permission.name()),
                (rs, row) -> rs.getObject(1, UUID.class)).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public PageResponse<LoanResponse> list(Context context, UUID group, int page, int size) {
        var params = context.parameters().addValue("permission", "LOAN_VIEW").addValue("size", size)
                .addValue("offset", (long) page * size);
        String where = " WHERE " + ScopeSql.group("g", "permission");
        if (group != null) { where += " AND l.group_id = :groupId"; params.addValue("groupId", group); }
        var ids = jdbc.query(ScopeSql.TREE + "SELECT l.id" + FROM + where + " ORDER BY l.created_at DESC, l.id LIMIT :size OFFSET :offset",
                params, (rs, row) -> rs.getObject(1, UUID.class));
        var items = ids.stream().map(id -> get(context, id)).toList();
        return new PageResponse<>(items, page, size, jdbc.queryForObject(ScopeSql.TREE + "SELECT count(*)" + FROM + where, params, Long.class));
    }
    public LoanResponse get(Context context, UUID id) {
        UUID group = require(context, id, Permission.LOAN_VIEW);
        boolean full = accountVisible(context, group);
        return jdbc.query("SELECT l.*, (SELECT t.id FROM loan_term_versions t WHERE t.loan_id = l.id AND t.effective_from <= :today"
                + " ORDER BY t.effective_from DESC, t.revision DESC LIMIT 1) AS effective_id FROM shg_loans l WHERE l.id = :id",
                context.parameters().addValue("id", id), (rs, row) -> new LoanResponse(id, group, rs.getObject("branch_id", UUID.class),
                        rs.getString("registration_reference"), rs.getString("currency"), rs.getString("status"), rs.getLong("version"),
                        term(id, rs.getObject("latest_terms_id", UUID.class), full), rs.getObject("effective_id", UUID.class),
                        rs.getObject("latest_schedule_id", UUID.class), context.today())).get(0);
    }
    public PageResponse<TermResponse> terms(Context context, UUID id, int page, int size) {
        UUID group = require(context, id, Permission.LOAN_VIEW); boolean full = accountVisible(context, group);
        var params = context.parameters().addValue("id", id).addValue("size", size).addValue("offset", (long) page * size);
        return new PageResponse<>(jdbc.query("SELECT * FROM loan_term_versions WHERE loan_id = :id ORDER BY revision DESC LIMIT :size OFFSET :offset",
                params, (rs, row) -> termRow(rs, full)), page, size,
                jdbc.queryForObject("SELECT count(*) FROM loan_term_versions WHERE loan_id = :id", params, Long.class));
    }
    public TermResponse term(Context context, UUID loan, UUID term) {
        UUID group = require(context, loan, Permission.LOAN_VIEW); return term(loan, term, accountVisible(context, group));
    }
    private TermResponse term(UUID loan, UUID id, boolean full) {
        return jdbc.query("SELECT * FROM loan_term_versions WHERE loan_id = :loan AND id = :id",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("loan", loan).addValue("id", id),
                (rs, row) -> termRow(rs, full)).stream().findFirst().orElseThrow(ApiException::missing);
    }
    private boolean accountVisible(Context context, UUID group) {
        return Boolean.TRUE.equals(jdbc.queryForObject(ScopeSql.TREE + "SELECT EXISTS(SELECT 1 FROM shg_groups g WHERE g.id = :groupId AND "
                + ScopeSql.group("g", "permission") + ")", context.parameters().addValue("groupId", group)
                .addValue("permission", "LOAN_ACCOUNT_VIEW"), Boolean.class));
    }
    private static MoneyAmount money(ResultSet rs, String column) throws SQLException {
        var value = rs.getBigDecimal(column); return value == null ? null : new MoneyAmount(value);
    }
    private static TermResponse termRow(ResultSet rs, boolean full) throws SQLException {
        String account = rs.getString("account_reference");
        var rate = rs.getBigDecimal("interest_rate_percent");
        var facts = new BankTerms(rs.getObject("effective_from", LocalDate.class), money(rs, "sanctioned_amount"), money(rs, "disbursed_amount"),
                rs.getObject("sanction_date", LocalDate.class), rs.getObject("disbursement_date", LocalDate.class), full ? account : null,
                rs.getString("tenure"), rs.getString("frequency"), money(rs, "installment_amount"), rate == null ? null : rate.toPlainString(),
                rs.getString("interest_rate_basis"), rs.getString("interest_method"), rs.getObject("first_due_date", LocalDate.class),
                rs.getObject("final_due_date", LocalDate.class), rs.getString("source_reference"));
        String mask = account == null ? null : "****" + (account.length() > 4 ? account.substring(account.length() - 4) : "");
        return new TermResponse(rs.getObject("id", UUID.class), rs.getInt("revision"), facts, full, mask);
    }
    public void create(Context context, UUID id, UUID group, UUID branch, String reference) {
        jdbc.update("INSERT INTO shg_loans(id, group_id, branch_id, registration_reference, currency, created_by, created_at)"
                + " VALUES (:id, :groupId, :branch, :reference, 'INR', :actorId, :now)", context.parameters().addValue("id", id)
                .addValue("groupId", group).addValue("branch", branch).addValue("reference", reference));
    }
    public long lockDraft(UUID id, long expectedVersion) {
        var params = new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("id", id);
        return jdbc.query("SELECT status, version FROM shg_loans WHERE id = :id FOR UPDATE", params, (rs, row) -> {
            if (!"DRAFT".equals(rs.getString("status")) || rs.getLong("version") != expectedVersion) { throw ApiException.conflict(); }
            return rs.getLong("version");
        }).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public void requireOwnTerms(UUID loan, UUID terms) {
        Integer count = jdbc.queryForObject("SELECT count(*) FROM loan_term_versions WHERE loan_id = :loan AND id = :terms",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("loan", loan).addValue("terms", terms), Integer.class);
        if (!Integer.valueOf(1).equals(count)) { throw ApiException.missing(); }
    }
    public int nextRevision(UUID loan) {
        return jdbc.queryForObject("SELECT coalesce(max(revision), 0) + 1 FROM loan_term_versions WHERE loan_id = :loan",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("loan", loan), Integer.class);
    }
    public void insertTerms(Context context, UUID id, UUID loan, int revision, BankTerms facts, String reason) {
        var params = context.parameters().addValue("id", id).addValue("loan", loan).addValue("revision", revision)
                .addValue("effective", facts.effectiveFrom()).addValue("sanctioned", facts.sanctionedAmount().value())
                .addValue("disbursed", facts.disbursedAmount().value()).addValue("sanctionDate", facts.sanctionDate())
                .addValue("disbursementDate", facts.disbursementDate()).addValue("account", facts.accountReference())
                .addValue("tenure", facts.tenure()).addValue("frequency", facts.frequency())
                .addValue("installment", facts.installmentAmount() == null ? null : facts.installmentAmount().value())
                .addValue("rate", facts.rate()).addValue("basis", facts.interestRateBasis()).addValue("method", facts.interestMethod())
                .addValue("first", facts.firstDueDate()).addValue("last", facts.finalDueDate()).addValue("source", facts.sourceReference()).addValue("reason", reason);
        jdbc.update("INSERT INTO loan_term_versions(id, loan_id, revision, effective_from, sanctioned_amount, disbursed_amount, sanction_date, disbursement_date,"
                + " account_reference, tenure, frequency, installment_amount, interest_rate_percent, interest_rate_basis, interest_method, first_due_date, final_due_date,"
                + " source_reference, reason, created_by, created_at) VALUES (:id, :loan, :revision, :effective, :sanctioned, :disbursed, :sanctionDate, :disbursementDate,"
                + " :account, :tenure, :frequency, :installment, :rate, :basis, :method, :first, :last, :source, :reason, :actorId, :now)", params);
    }
    public long attachTerms(UUID id, UUID terms) { return attach(id, terms, "latest_terms_id"); }
    public void requireRepaymentRead(Context context, UUID loan) {
        Boolean allowed = jdbc.queryForObject(ScopeSql.TREE + "SELECT EXISTS(SELECT 1" + FROM
                + "WHERE l.id = :id AND (" + ScopeSql.group("g", "record") + " OR " + ScopeSql.group("g", "view") + "))",
                context.parameters().addValue("id", loan).addValue("record", "REPAYMENT_RECORD").addValue("view", "REPAYMENT_VIEW"), Boolean.class);
        if (!Boolean.TRUE.equals(allowed)) { throw ApiException.missing(); }
    }
    public org.shg.loans.contract.RepaymentLoanDirectory.Snapshot lockRepaymentContext(UUID loan) {
        return jdbc.query("SELECT * FROM shg_loans WHERE id = :id FOR UPDATE",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("id", loan),
                (rs, row) -> new org.shg.loans.contract.RepaymentLoanDirectory.Snapshot(loan, rs.getObject("group_id", UUID.class),
                        rs.getString("status"), rs.getString("currency"), rs.getObject("latest_terms_id", UUID.class),
                        rs.getObject("latest_schedule_id", UUID.class))).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public long attachSchedule(UUID id, UUID schedule) { return attach(id, schedule, "latest_schedule_id"); }
    private long attach(UUID id, UUID snapshot, String trustedColumn) {
        return jdbc.queryForObject("UPDATE shg_loans SET " + trustedColumn + " = :snapshot, version = version + 1 WHERE id = :id RETURNING version",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("id", id).addValue("snapshot", snapshot), Long.class);
    }
}
