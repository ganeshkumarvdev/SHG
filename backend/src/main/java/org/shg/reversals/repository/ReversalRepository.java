package org.shg.reversals.repository;

import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.ledger.contract.PaymentReversalDirectory.Posted;
import org.shg.reversals.api.ReversalController.*;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ReversalRepository {
    private static final String FROM=" FROM payment_reversal_requests q LEFT JOIN payment_reversal_decisions d ON d.request_id=q.id ";
    private static final String SELECT="SELECT q.*,coalesce(d.verdict,'REQUESTED') AS status,d.id AS decision_id,d.verdict,d.decided_by,d.decided_at,d.bank_reversal_confirmed,d.reason AS decision_reason";
    private final NamedParameterJdbcTemplate jdbc;
    public ReversalRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    private static View row(java.sql.ResultSet rs) throws java.sql.SQLException {
        UUID decision=rs.getObject("decision_id",UUID.class);
        return new View(rs.getObject("id",UUID.class),rs.getObject("submission_id",UUID.class),rs.getObject("original_batch_id",UUID.class),rs.getObject("loan_id",UUID.class),
                rs.getInt("revision"),rs.getObject("requested_by",UUID.class),rs.getTimestamp("requested_at").toInstant(),rs.getString("bank_evidence_reference"),rs.getString("reason"),rs.getString("status"),
                decision==null?null:new Decision(decision,rs.getString("verdict"),rs.getObject("decided_by",UUID.class),rs.getTimestamp("decided_at").toInstant(),rs.getBoolean("bank_reversal_confirmed"),rs.getString("decision_reason")));
    }
    public View get(Context context,UUID submission,UUID request) {
        return jdbc.query(SELECT+FROM+"WHERE q.id=:request AND q.submission_id=:submission",context.parameters().addValue("request",request).addValue("submission",submission),(rs,n)->row(rs))
                .stream().findFirst().orElseThrow(ApiException::missing);
    }
    public PageResponse<View> history(Context context,UUID submission,int page,int size) {
        var params=context.parameters().addValue("submission",submission).addValue("size",size).addValue("offset",(long)page*size);
        return new PageResponse<>(jdbc.query(SELECT+FROM+"WHERE q.submission_id=:submission ORDER BY q.revision DESC LIMIT :size OFFSET :offset",params,(rs,n)->row(rs)),page,size,
                jdbc.queryForObject("SELECT count(*) FROM payment_reversal_requests WHERE submission_id=:submission",params,Long.class));
    }
    public int current(Context context,UUID submission) { return jdbc.queryForObject("SELECT coalesce(max(revision),0) FROM payment_reversal_requests WHERE submission_id=:submission",context.parameters().addValue("submission",submission),Integer.class); }
    public boolean pending(Context context,UUID submission) { return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM payment_reversal_requests q WHERE q.submission_id=:submission AND NOT EXISTS(SELECT 1 FROM payment_reversal_decisions d WHERE d.request_id=q.id))",context.parameters().addValue("submission",submission),Boolean.class)); }
    public View requirePending(Context context,UUID submission,UUID request,int expected) {
        var view=get(context,submission,request);
        if(!"REQUESTED".equals(view.status()) || view.revision()!=expected) { throw ApiException.conflict(); }return view;
    }
    public Requested insert(Context context,Posted source,Request body) {
        UUID id=UUID.randomUUID();int revision=body.expectedRequestRevision()+1;
        jdbc.update("""
                INSERT INTO payment_reversal_requests(id,submission_id,original_batch_id,loan_id,revision,bank_evidence_reference,reason,requested_by,requested_at)
                VALUES (:id,:submission,:batch,:loan,:revision,:reference,:reason,:actorId,:now)
                """,context.parameters().addValue("id",id).addValue("submission",source.submissionId()).addValue("batch",source.batchId()).addValue("loan",source.loanId())
                .addValue("revision",revision).addValue("reference",body.bankEvidenceReference()).addValue("reason",body.reason()));
        return new Requested(id,source.submissionId(),revision,"REQUESTED");
    }
    public UUID decision(Context context,UUID request,Decide body) {
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO payment_reversal_decisions(id,request_id,verdict,bank_reversal_confirmed,reason,decided_by,decided_at) VALUES (:id,:request,:verdict,:confirmed,:reason,:actorId,:now)",
                context.parameters().addValue("id",id).addValue("request",request).addValue("verdict",body.verdict().name()).addValue("confirmed",body.bankReversalConfirmed()).addValue("reason",body.reason()));return id;
    }
    public void pin(Context context,UUID decision,UUID request,UUID evidence,String hash) {
        jdbc.update("INSERT INTO payment_reversal_decision_evidence(decision_id,request_id,evidence_id,sha256) VALUES (:decision,:request,:evidence,:hash)",
                context.parameters().addValue("decision",decision).addValue("request",request).addValue("evidence",evidence).addValue("hash",hash));
    }
    public CounterLedger ledger(Context context,UUID request) {
        var params=context.parameters().addValue("request",request);
        var entries=jdbc.query("SELECT e.* FROM financial_ledger_reversal_entries e JOIN financial_ledger_reversals r ON r.id=e.reversal_id JOIN payment_reversal_decisions d ON d.id=r.decision_id WHERE d.request_id=:request ORDER BY e.account,e.installment_id,e.id",params,
                (rs,n)->new CounterEntry(rs.getObject("id",UUID.class),rs.getObject("original_entry_id",UUID.class),rs.getString("side"),rs.getString("account"),rs.getObject("installment_id",UUID.class),new MoneyAmount(rs.getBigDecimal("amount"))));
        return jdbc.query("SELECT r.* FROM financial_ledger_reversals r JOIN payment_reversal_decisions d ON d.id=r.decision_id WHERE d.request_id=:request",params,
                (rs,n)->new CounterLedger(rs.getObject("id",UUID.class),rs.getObject("original_batch_id",UUID.class),new MoneyAmount(rs.getBigDecimal("amount")),rs.getObject("posted_by",UUID.class),rs.getTimestamp("posted_at").toInstant(),entries))
                .stream().findFirst().orElseThrow(ApiException::missing);
    }
}
