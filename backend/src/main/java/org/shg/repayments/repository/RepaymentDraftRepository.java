package org.shg.repayments.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.shg.authorization.contract.ScopeSql;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.contract.RepaymentLoanDirectory.Snapshot;
import org.shg.repayments.api.RepaymentDraftResponse;
import org.shg.repayments.api.RepaymentDraftResponse.*;
import org.shg.repayments.domain.RepaymentFacts;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RepaymentDraftRepository {
    public record Record(UUID id, UUID loan, String status, long version, UUID author, Instant createdAt,
                         UUID revisionId, int revision) { }
    private static final String FROM = " FROM repayment_drafts d JOIN shg_loans l ON l.id=d.loan_id JOIN shg_groups g ON g.id=l.group_id"
            + " JOIN repayment_draft_revisions r ON r.id=d.current_revision_id ";
    private static final String REVISION = "SELECT r.*, (r.captured_terms_version_id IS DISTINCT FROM l.latest_terms_id"
            + " OR r.captured_schedule_version_id IS DISTINCT FROM l.latest_schedule_id) AS context_changed"
            + " FROM repayment_draft_revisions r JOIN shg_loans l ON l.id=r.loan_id";
    private final NamedParameterJdbcTemplate jdbc;
    public RepaymentDraftRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
    private static String scope(boolean owned) {
        String own = "(d.created_by=:actorId AND " + ScopeSql.group("g", "record") + ")";
        return owned ? own : "(" + own + " OR " + ScopeSql.group("g", "view") + ")";
    }
    private static org.springframework.jdbc.core.namedparam.MapSqlParameterSource parameters(Context context) {
        return context.parameters().addValue("record", "REPAYMENT_RECORD").addValue("view", "REPAYMENT_VIEW");
    }
    private static Record row(ResultSet rs) throws SQLException {
        return new Record(rs.getObject("id", UUID.class), rs.getObject("loan_id", UUID.class), rs.getString("status"), rs.getLong("version"),
                rs.getObject("created_by", UUID.class), rs.getTimestamp("created_at").toInstant(), rs.getObject("current_revision_id", UUID.class), rs.getInt("revision"));
    }
    public Record require(Context context, UUID id, boolean owned) {
        return jdbc.query(ScopeSql.TREE + "SELECT d.*,r.revision" + FROM + "WHERE d.id=:id AND " + scope(owned),
                parameters(context).addValue("id", id), (rs, number) -> row(rs)).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public Record requireEditable(Context context, UUID id) {
        String manager = "(" + ScopeSql.group("g", "manage") + " AND " + ScopeSql.group("g", "view") + ")";
        return jdbc.query(ScopeSql.TREE + "SELECT d.*,r.revision" + FROM + "WHERE d.id=:id AND (" + scope(true) + " OR " + manager + ")",
                parameters(context).addValue("manage", "REPAYMENT_MANAGE").addValue("id", id), (rs, number) -> row(rs))
                .stream().findFirst().orElseThrow(ApiException::missing);
    }
    public PageResponse<RepaymentDraftResponse> list(Context context, UUID loan, int page, int size) {
        var params = parameters(context).addValue("size", size).addValue("offset", (long) page * size);
        String where = " WHERE " + scope(false);
        if (loan != null) { where += " AND l.id=:loan"; params.addValue("loan", loan); }
        var ids = jdbc.query(ScopeSql.TREE + "SELECT d.id" + FROM + where + " ORDER BY d.created_at DESC,d.id LIMIT :size OFFSET :offset",
                params, (rs, number) -> rs.getObject(1, UUID.class));
        return new PageResponse<>(ids.stream().map(id -> get(context, id)).toList(), page, size,
                jdbc.queryForObject(ScopeSql.TREE + "SELECT count(*)" + FROM + where, params, Long.class));
    }
    public RepaymentDraftResponse get(Context context, UUID id) {
        var record = require(context, id, false);
        var cancellations = jdbc.query("SELECT * FROM repayment_draft_cancellations WHERE draft_id=:id", context.parameters().addValue("id", id),
                (rs, number) -> new Cancellation(rs.getObject("id", UUID.class), rs.getString("reason"), rs.getObject("created_by", UUID.class), rs.getTimestamp("created_at").toInstant()));
        return new RepaymentDraftResponse(id, record.loan(), record.status(), record.version(), record.author(), record.createdAt(),
                revision(context, id, record.revisionId()), cancellations.isEmpty() ? null : cancellations.get(0));
    }
    private static Revision revisionRow(ResultSet rs) throws SQLException {
        var facts = new RepaymentFacts(rs.getObject("payment_date", LocalDate.class), new MoneyAmount(rs.getBigDecimal("amount")),
                rs.getString("payment_mode"), rs.getString("bank_reference"), rs.getString("receipt_number"), rs.getString("remarks"));
        return new Revision(rs.getObject("id", UUID.class), rs.getInt("revision"), rs.getString("currency"), facts,
                rs.getObject("captured_terms_version_id", UUID.class), rs.getObject("captured_schedule_version_id", UUID.class),
                rs.getBoolean("context_changed"), rs.getString("reason"), rs.getObject("created_by", UUID.class), rs.getTimestamp("created_at").toInstant());
    }
    public Revision revision(Context context, UUID draft, UUID revision) {
        require(context, draft, false);
        return jdbc.query(REVISION + " WHERE r.draft_id=:draft AND r.id=:revision", context.parameters().addValue("draft", draft).addValue("revision", revision),
                (rs, number) -> revisionRow(rs)).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public PageResponse<Revision> revisions(Context context, UUID draft, int page, int size) {
        require(context, draft, false);
        var params = context.parameters().addValue("draft", draft).addValue("size", size).addValue("offset", (long) page * size);
        return new PageResponse<>(jdbc.query(REVISION + " WHERE r.draft_id=:draft ORDER BY r.revision DESC LIMIT :size OFFSET :offset", params,
                (rs, number) -> revisionRow(rs)), page, size,
                jdbc.queryForObject("SELECT count(*) FROM repayment_draft_revisions WHERE draft_id=:draft", params, Long.class));
    }
    public void create(Context context, UUID draft, UUID loan) {
        jdbc.update("INSERT INTO repayment_drafts(id,loan_id,created_by,created_at) VALUES (:id,:loan,:actorId,:now)",
                context.parameters().addValue("id", draft).addValue("loan", loan));
    }
    public Record lock(UUID id, long version) {
        return lock(id,version,false);
    }
    public Record lockForCorrection(UUID id,long version) { return lock(id,version,true); }
    private Record lock(UUID id,long version,boolean returned) {
        return jdbc.query("SELECT d.*,r.revision FROM repayment_drafts d JOIN repayment_draft_revisions r ON r.id=d.current_revision_id"
                + " WHERE d.id=:id FOR UPDATE OF d", new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("id", id), (rs, number) -> {
                    var record = row(rs);
                    if (!("DRAFT".equals(record.status()) || (returned && "RETURNED_FOR_CORRECTION".equals(record.status()))) || record.version() != version) { throw ApiException.conflict(); }
                    return record;
                }).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public void insertRevision(Context context, UUID id, UUID draft, int revision, Snapshot loan, RepaymentFacts facts, String reason) {
        jdbc.update("""
                INSERT INTO repayment_draft_revisions(id,draft_id,loan_id,revision,payment_date,amount,currency,payment_mode,
                    bank_reference,receipt_number,remarks,captured_terms_version_id,captured_schedule_version_id,reason,created_by,created_at)
                VALUES (:id,:draft,:loan,:revision,:date,:amount,:currency,:mode,:bank,:receipt,:remarks,:terms,:schedule,:reason,:actorId,:now)
                """, context.parameters().addValue("id", id).addValue("draft", draft).addValue("loan", loan.id()).addValue("revision", revision)
                .addValue("date", facts.paymentDate()).addValue("amount", facts.amount().value()).addValue("currency", loan.currency())
                .addValue("mode", facts.paymentMode()).addValue("bank", facts.bankReference()).addValue("receipt", facts.receiptNumber())
                .addValue("remarks", facts.remarks()).addValue("terms", loan.termsId()).addValue("schedule", loan.scheduleId()).addValue("reason", reason));
    }
    public long attach(Context context, UUID draft, UUID revision) {
        return jdbc.queryForObject("UPDATE repayment_drafts SET current_revision_id=:revision,status='DRAFT',version=version+1 WHERE id=:id RETURNING version",
                context.parameters().addValue("id", draft).addValue("revision", revision), Long.class);
    }
    public long cancel(Context context, UUID draft, String reason) {
        UUID cancellation = UUID.randomUUID();
        jdbc.update("INSERT INTO repayment_draft_cancellations(id,draft_id,reason,created_by,created_at) VALUES (:id,:draft,:reason,:actorId,:now)",
                context.parameters().addValue("id", cancellation).addValue("draft", draft).addValue("reason", reason));
        return jdbc.queryForObject("UPDATE repayment_drafts SET status='CANCELLED',cancellation_id=:cancellation,version=version+1 WHERE id=:draft RETURNING version",
                context.parameters().addValue("draft", draft).addValue("cancellation", cancellation), Long.class);
    }
}
