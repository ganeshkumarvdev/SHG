package org.shg.ledger.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.shg.allocations.api.AllocationController.Detail;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.ledger.api.LedgerController.*;
import org.shg.ledger.contract.PaymentReversalDirectory.Posted;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class LedgerRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public LedgerRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public void requireAvailable(Context context,UUID loan,Detail plan) {
        if(!plan.lines().isEmpty()) {
            jdbc.query("SELECT id FROM loan_schedules WHERE loan_id=:loan AND id IN (:ids) ORDER BY id FOR UPDATE",
                    context.parameters().addValue("loan",loan).addValue("ids",plan.lines().stream().map(line->line.installmentId()).toList()),(rs,n)->rs.getObject(1,UUID.class));
        }
        for(var line:plan.lines()) {
            BigDecimal applied=jdbc.queryForObject("SELECT coalesce(sum(amount),0) FROM effective_repayment_allocations WHERE installment_id=:id",
                    context.parameters().addValue("id",line.installmentId()),BigDecimal.class);
            if(applied.add(line.amount().value()).compareTo(line.scheduledTotal().value())>0) {
                throw new ApiException(409,"INSTALLMENT_BALANCE_CHANGED","A proposed allocation exceeds the remaining scheduled amount; prepare a corrected plan.");
            }
        }
    }
    public UUID post(Context context,UUID approval,Detail detail) {
        var plan=detail.plan();UUID batch=UUID.randomUUID();
        jdbc.update("INSERT INTO financial_ledger_batches(id,approval_id,loan_id,amount,posted_by,posted_at) VALUES (:id,:approval,:loan,:amount,:actorId,:now)",
                context.parameters().addValue("id",batch).addValue("approval",approval).addValue("loan",plan.loanId()).addValue("amount",plan.receiptAmount().value()));
        entry(context,batch,plan.loanId(),"DEBIT","RECEIPT_CONTROL",null,plan.receiptAmount());
        for(var line:detail.lines()) {
            jdbc.update("""
                    INSERT INTO repayment_allocations(id,approval_id,plan_id,loan_id,schedule_version_id,installment_id,amount)
                    VALUES (:id,:approval,:plan,:loan,:schedule,:installment,:amount)
                    """,context.parameters().addValue("id",UUID.randomUUID()).addValue("approval",approval).addValue("plan",plan.id()).addValue("loan",plan.loanId())
                    .addValue("schedule",plan.scheduleVersionId()).addValue("installment",line.installmentId()).addValue("amount",line.amount().value()));
            entry(context,batch,plan.loanId(),"CREDIT","INSTALLMENT_APPLICATION",line.installmentId(),line.amount());
        }
        if(plan.unappliedAmount().value().signum()>0) { entry(context,batch,plan.loanId(),"CREDIT","UNAPPLIED_CONTROL",null,plan.unappliedAmount()); }
        return batch;
    }
    private void entry(Context context,UUID batch,UUID loan,String side,String account,UUID installment,MoneyAmount amount) {
        jdbc.update("INSERT INTO financial_ledger_entries(id,batch_id,loan_id,side,account,installment_id,amount) VALUES (:id,:batch,:loan,:side,:account,:installment,:amount)",
                context.parameters().addValue("id",UUID.randomUUID()).addValue("batch",batch).addValue("loan",loan).addValue("side",side).addValue("account",account)
                .addValue("installment",installment).addValue("amount",amount.value()));
    }
    public Batch batch(Context context,UUID submission) {
        var params=context.parameters().addValue("submission",submission);
        var entries=jdbc.query("""
                SELECT e.* FROM financial_ledger_entries e JOIN financial_ledger_batches b ON b.id=e.batch_id
                  JOIN payment_approvals a ON a.id=b.approval_id WHERE a.submission_id=:submission ORDER BY e.account,e.installment_id,e.id
                """,params,(rs,n)->new Entry(rs.getObject("id",UUID.class),rs.getString("side"),rs.getString("account"),rs.getObject("installment_id",UUID.class),new MoneyAmount(rs.getBigDecimal("amount"))));
        return jdbc.query("SELECT b.*,r.id AS reversal_id FROM financial_ledger_batches b JOIN payment_approvals a ON a.id=b.approval_id LEFT JOIN financial_ledger_reversals r ON r.original_batch_id=b.id WHERE a.submission_id=:submission",params,
                (rs,n)->new Batch(rs.getObject("id",UUID.class),rs.getObject("approval_id",UUID.class),rs.getObject("loan_id",UUID.class),rs.getString("currency"),
                        new MoneyAmount(rs.getBigDecimal("amount")),rs.getObject("posted_by",UUID.class),rs.getTimestamp("posted_at").toInstant(),entries,
                        rs.getObject("reversal_id")==null?"POSTED":"REVERSED",rs.getObject("reversal_id",UUID.class)))
                .stream().findFirst().orElseThrow(ApiException::missing);
    }
    private UUID schedule(Context context,UUID loan) {
        return jdbc.query("SELECT schedule_version_id FROM loan_approvals WHERE loan_id=:loan",context.parameters().addValue("loan",loan),(rs,n)->rs.getObject(1,UUID.class))
                .stream().findFirst().orElseThrow(()->new ApiException(409,"APPROVED_LOAN_REQUIRED","An Admin-approved bank schedule is required for this projection."));
    }
    private BigDecimal sum(Context context,String trustedSql,UUID loan,UUID schedule) {
        return jdbc.queryForObject(trustedSql,context.parameters().addValue("loan",loan).addValue("schedule",schedule),BigDecimal.class);
    }
    private static String text(BigDecimal value) { return value.setScale(2).toPlainString(); }
    public Summary summary(Context context,UUID loan) {
        UUID schedule=schedule(context,loan);
        var total=sum(context,"SELECT coalesce(sum(total),0) FROM loan_schedules WHERE loan_id=:loan AND schedule_version_id=:schedule",loan,schedule);
        var applied=sum(context,"SELECT coalesce(sum(amount),0) FROM effective_repayment_allocations WHERE loan_id=:loan AND schedule_version_id=:schedule",loan,schedule);
        var receipts=sum(context,"SELECT coalesce(sum(amount),0) FROM financial_ledger_batches WHERE loan_id=:loan",loan,schedule);
        var reversed=sum(context,"SELECT coalesce(sum(amount),0) FROM financial_ledger_reversals WHERE loan_id=:loan",loan,schedule);
        var unapplied=sum(context,"SELECT coalesce(sum(e.amount),0) FROM financial_ledger_entries e WHERE e.loan_id=:loan AND e.account='UNAPPLIED_CONTROL' AND NOT EXISTS(SELECT 1 FROM financial_ledger_reversals r WHERE r.original_batch_id=e.batch_id)",loan,schedule);
        return new Summary(loan,schedule,text(total),text(receipts),text(applied),text(unapplied),text(total.subtract(applied)),context.today(),"APPROVED_SCHEDULE_MINUS_NET_POSTED_ALLOCATIONS",false,text(reversed),text(receipts.subtract(reversed)));
    }
    public PageResponse<Installment> installments(Context context,UUID loan,int page,int size) {
        UUID schedule=schedule(context,loan);var params=context.parameters().addValue("loan",loan).addValue("schedule",schedule).addValue("size",size).addValue("offset",(long)page*size);
        var items=jdbc.query("""
                SELECT s.*,coalesce((SELECT sum(a.amount) FROM effective_repayment_allocations a WHERE a.installment_id=s.id),0) AS applied
                  FROM loan_schedules s WHERE s.loan_id=:loan AND s.schedule_version_id=:schedule
                  ORDER BY s.due_date,s.installment_number LIMIT :size OFFSET :offset
                """,params,(rs,n)->{
                    var total=rs.getBigDecimal("total");var applied=rs.getBigDecimal("applied");var unpaid=total.subtract(applied);LocalDate due=rs.getObject("due_date",LocalDate.class);
                    String state=total.signum()==0?"NO_SCHEDULED_AMOUNT":unpaid.signum()==0?"PAID":due.isBefore(context.today())?"OVERDUE":due.equals(context.today())?"DUE":"UPCOMING";
                    return new Installment(rs.getObject("id",UUID.class),rs.getInt("installment_number"),due,new MoneyAmount(total),new MoneyAmount(applied),new MoneyAmount(unpaid),state);
                });
        return new PageResponse<>(items,page,size,jdbc.queryForObject("SELECT count(*) FROM loan_schedules WHERE loan_id=:loan AND schedule_version_id=:schedule",params,Long.class));
    }
    public Posted postedSource(Context context,UUID submission,boolean lock) {
        return jdbc.query("""
                SELECT b.*,a.submission_id,l.status AS loan_status,EXISTS(SELECT 1 FROM financial_ledger_reversals r WHERE r.original_batch_id=b.id) AS reversed
                  FROM financial_ledger_batches b JOIN payment_approvals a ON a.id=b.approval_id JOIN shg_loans l ON l.id=b.loan_id
                  WHERE a.submission_id=:submission
                """+(lock?" FOR UPDATE OF l,b":""),context.parameters().addValue("submission",submission),(rs,n)->new Posted(rs.getObject("id",UUID.class),
                rs.getObject("approval_id",UUID.class),submission,rs.getObject("loan_id",UUID.class),new MoneyAmount(rs.getBigDecimal("amount")),rs.getString("loan_status"),rs.getBoolean("reversed")))
                .stream().findFirst().orElseThrow(()->new ApiException(409,"POSTED_PAYMENT_REQUIRED","Only an officially posted payment can be reversed."));
    }
    public UUID compensate(Context context,UUID decision,Posted source) {
        UUID id=UUID.randomUUID();
        jdbc.update("INSERT INTO financial_ledger_reversals(id,decision_id,request_id,original_batch_id,loan_id,amount,posted_by,posted_at) SELECT :id,id,request_id,:batch,:loan,:amount,:actorId,:now FROM payment_reversal_decisions WHERE id=:decision",
                context.parameters().addValue("id",id).addValue("decision",decision).addValue("batch",source.batchId()).addValue("loan",source.loanId()).addValue("amount",source.amount().value()));
        var params=context.parameters().addValue("original",source.batchId()).addValue("reversal",id).addValue("approval",source.approvalId());
        var entries=jdbc.queryForList("SELECT id FROM financial_ledger_entries WHERE batch_id=:original ORDER BY id",params,UUID.class);
        for(UUID entry:entries) {
            jdbc.update("""
                    INSERT INTO financial_ledger_reversal_entries(id,reversal_id,original_entry_id,loan_id,installment_id,side,account,amount)
                    SELECT :id,:reversal,id,loan_id,installment_id,CASE WHEN side='DEBIT' THEN 'CREDIT' ELSE 'DEBIT' END,account,amount
                      FROM financial_ledger_entries WHERE id=:entry
                    """,params.addValue("id",UUID.randomUUID()).addValue("entry",entry));
        }
        var allocations=jdbc.queryForList("SELECT id FROM repayment_allocations WHERE approval_id=:approval ORDER BY installment_id",params,UUID.class);
        for(UUID allocation:allocations) {
            jdbc.update("""
                    INSERT INTO repayment_allocation_reversals(id,reversal_id,original_allocation_id,loan_id,schedule_version_id,installment_id,amount)
                    SELECT :id,:reversal,id,loan_id,schedule_version_id,installment_id,amount FROM repayment_allocations WHERE id=:allocation
                    """,params.addValue("id",UUID.randomUUID()).addValue("allocation",allocation));
        }
        return id;
    }
}
