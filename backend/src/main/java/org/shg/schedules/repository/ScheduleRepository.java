package org.shg.schedules.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.schedules.api.ScheduleController.Capture;
import org.shg.schedules.api.ScheduleController.Summary;
import org.shg.schedules.domain.Installment;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ScheduleRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public ScheduleRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc = jdbc; }
    public int nextRevision(Context context, UUID loan) {
        return jdbc.queryForObject("SELECT coalesce(max(revision), 0) + 1 FROM loan_schedule_versions WHERE loan_id = :loan",
                context.parameters().addValue("loan", loan), Integer.class);
    }
    public void insert(Context context, UUID loan, UUID id, int revision, Capture body) {
        jdbc.update("INSERT INTO loan_schedule_versions(id, loan_id, terms_version_id, revision, effective_from, source_reference, reason, created_by, created_at)"
                + " VALUES (:id, :loan, :terms, :revision, :effective, :source, :reason, :actorId, :now)", context.parameters()
                .addValue("id", id).addValue("loan", loan).addValue("terms", body.termsVersionId()).addValue("revision", revision)
                .addValue("effective", body.effectiveFrom()).addValue("source", body.sourceReference()).addValue("reason", body.reason()));
        for (var row : body.installments()) {
            jdbc.update("INSERT INTO loan_schedules(id, loan_id, schedule_version_id, installment_number, due_date, principal, interest, charges, total)"
                    + " VALUES (:id, :loan, :schedule, :number, :due, :principal, :interest, :charges, :total)", context.parameters()
                    .addValue("id", UUID.randomUUID()).addValue("loan", loan).addValue("schedule", id).addValue("number", row.installmentNumber())
                    .addValue("due", row.dueDate()).addValue("principal", value(row.principal())).addValue("interest", value(row.interest()))
                    .addValue("charges", value(row.charges())).addValue("total", value(row.total())));
        }
    }
    private static java.math.BigDecimal value(MoneyAmount amount) { return amount == null ? null : amount.value(); }
    private static MoneyAmount money(ResultSet rs, String column) throws SQLException {
        var amount = rs.getBigDecimal(column); return amount == null ? null : new MoneyAmount(amount);
    }
    private static final String SUMMARY = "SELECT s.*, (SELECT count(*) FROM loan_schedules i WHERE i.schedule_version_id = s.id) AS entries,"
            + " (SELECT coalesce(sum(i.total), 0) FROM loan_schedules i WHERE i.schedule_version_id = s.id) AS scheduled_total FROM loan_schedule_versions s";
    private static Summary summary(ResultSet rs) throws SQLException {
        return new Summary(rs.getObject("id", UUID.class), rs.getObject("terms_version_id", UUID.class), rs.getInt("revision"),
                rs.getObject("effective_from", LocalDate.class), rs.getString("source_reference"), rs.getString("capture_state"),
                rs.getLong("entries"), rs.getBigDecimal("scheduled_total").setScale(2).toPlainString());
    }
    public PageResponse<Summary> list(Context context, UUID loan, int page, int size) {
        var params = context.parameters().addValue("loan", loan).addValue("size", size).addValue("offset", (long) page * size);
        return new PageResponse<>(jdbc.query(SUMMARY + " WHERE s.loan_id = :loan ORDER BY s.revision DESC LIMIT :size OFFSET :offset", params,
                (rs, row) -> summary(rs)), page, size,
                jdbc.queryForObject("SELECT count(*) FROM loan_schedule_versions WHERE loan_id = :loan", params, Long.class));
    }
    public Summary get(Context context, UUID loan, UUID id) {
        return jdbc.query(SUMMARY + " WHERE s.loan_id = :loan AND s.id = :id", context.parameters().addValue("loan", loan).addValue("id", id),
                (rs, row) -> summary(rs)).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public PageResponse<Installment> installments(Context context, UUID loan, UUID id, int page, int size) {
        get(context, loan, id);
        var params = context.parameters().addValue("loan", loan).addValue("id", id).addValue("size", size).addValue("offset", (long) page * size);
        String where = " FROM loan_schedules WHERE loan_id = :loan AND schedule_version_id = :id";
        return new PageResponse<>(jdbc.query("SELECT *" + where + " ORDER BY installment_number LIMIT :size OFFSET :offset", params,
                (rs, row) -> new Installment(rs.getInt("installment_number"), rs.getObject("due_date", LocalDate.class), money(rs, "principal"),
                        money(rs, "interest"), money(rs, "charges"), money(rs, "total"))), page, size,
                jdbc.queryForObject("SELECT count(*)" + where, params, Long.class));
    }
}
