package org.shg.allocations.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.shg.allocations.api.AllocationController.*;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AllocationRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public AllocationRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public int current(Context context,UUID submission) {
        return jdbc.queryForObject("SELECT coalesce(max(revision),0) FROM repayment_allocation_plans WHERE submission_id=:submission",context.parameters().addValue("submission",submission),Integer.class);
    }
    public Prepared insert(Context context,Preview preview,UUID revision,Prepare body) {
        UUID id=UUID.randomUUID();int number=preview.currentPlanRevision()+1;
        jdbc.update("""
                INSERT INTO repayment_allocation_plans(id,submission_id,loan_id,revision_id,verification_id,loan_approval_id,schedule_version_id,
                  allocation_setting_id,revision,receipt_amount,unapplied_amount,advance_requested,bank_source_reference,reason,prepared_by,prepared_at)
                VALUES (:id,:submission,:loan,:facts,:verification,:approval,:schedule,:setting,:revision,:amount,:unapplied,:advance,:source,:reason,:actorId,:now)
                """,context.parameters().addValue("id",id).addValue("submission",preview.submissionId()).addValue("loan",preview.loanId()).addValue("facts",revision)
                .addValue("verification",preview.verificationId()).addValue("approval",preview.loanApprovalId()).addValue("schedule",preview.scheduleVersionId())
                .addValue("setting",preview.allocationSettingId()).addValue("revision",number).addValue("amount",preview.receiptAmount().value())
                .addValue("unapplied",body.unappliedAmount().value()).addValue("advance",body.advanceRequested()).addValue("source",body.bankSourceReference()).addValue("reason",body.reason()));
        for(var line:preview.lines()) {
            jdbc.update("INSERT INTO repayment_allocation_plan_lines(plan_id,loan_id,schedule_version_id,installment_id,amount) VALUES (:plan,:loan,:schedule,:installment,:amount)",
                    context.parameters().addValue("plan",id).addValue("loan",preview.loanId()).addValue("schedule",preview.scheduleVersionId()).addValue("installment",line.installmentId()).addValue("amount",line.amount().value()));
        }
        return new Prepared(id,preview.submissionId(),number,"PREPARED");
    }
    private static Plan row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Plan(rs.getObject("id",UUID.class),rs.getObject("submission_id",UUID.class),rs.getObject("loan_id",UUID.class),rs.getObject("revision_id",UUID.class),
                rs.getObject("verification_id",UUID.class),rs.getObject("loan_approval_id",UUID.class),rs.getObject("schedule_version_id",UUID.class),rs.getObject("allocation_setting_id",UUID.class),
                rs.getInt("revision"),new MoneyAmount(rs.getBigDecimal("receipt_amount")),new MoneyAmount(rs.getBigDecimal("unapplied_amount")),rs.getBoolean("advance_requested"),
                rs.getObject("prepared_by",UUID.class),rs.getTimestamp("prepared_at").toInstant(),rs.getString("bank_source_reference"),rs.getString("reason"),"PREPARED");
    }
    public PageResponse<Plan> history(Context context,UUID submission,int page,int size) {
        var params=context.parameters().addValue("submission",submission).addValue("size",size).addValue("offset",(long)page*size);
        return new PageResponse<>(jdbc.query("SELECT * FROM repayment_allocation_plans WHERE submission_id=:submission ORDER BY revision DESC LIMIT :size OFFSET :offset",params,(rs,n)->row(rs)),page,size,
                jdbc.queryForObject("SELECT count(*) FROM repayment_allocation_plans WHERE submission_id=:submission",params,Long.class));
    }
    public Detail detail(Context context,UUID submission,UUID id) {
        var params=context.parameters().addValue("submission",submission).addValue("id",id);
        var plan=jdbc.query("SELECT * FROM repayment_allocation_plans WHERE submission_id=:submission AND id=:id",params,(rs,n)->row(rs)).stream().findFirst().orElseThrow(ApiException::missing);
        var lines=jdbc.query("""
                SELECT e.id,e.installment_number,e.due_date,e.total,p.amount,r.payment_date
                FROM repayment_allocation_plan_lines p JOIN loan_schedules e ON e.id=p.installment_id
                JOIN repayment_allocation_plans a ON a.id=p.plan_id JOIN repayment_draft_revisions r ON r.id=a.revision_id
                WHERE p.plan_id=:id ORDER BY e.due_date,e.installment_number
                """,params,(rs,n)->new Proposed(rs.getObject("id",UUID.class),rs.getInt("installment_number"),rs.getObject("due_date",LocalDate.class),
                new MoneyAmount(rs.getBigDecimal("total")),new MoneyAmount(rs.getBigDecimal("amount")),rs.getObject("due_date",LocalDate.class).isAfter(rs.getObject("payment_date",LocalDate.class))));
        boolean posted=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM payment_approvals WHERE plan_id=:id AND verdict='APPROVED')",params,Boolean.class));
        boolean reversed=Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM payment_approvals a JOIN financial_ledger_batches b ON b.approval_id=a.id JOIN financial_ledger_reversals r ON r.original_batch_id=b.id WHERE a.plan_id=:id)",params,Boolean.class));
        return new Detail(plan,List.copyOf(lines),"ORIGINAL_SCHEDULE_TOTALS_ONLY",reversed?"REVERSED":posted?"POSTED":"NONE");
    }
}
