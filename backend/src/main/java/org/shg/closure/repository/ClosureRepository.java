package org.shg.closure.repository;

import java.util.*;
import java.time.Instant;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.closure.api.LoanClosureController.*;
import org.shg.loans.contract.LoanClosureDirectory.Snapshot;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ClosureRepository {
    private final NamedParameterJdbcTemplate jdbc;
    public ClosureRepository(NamedParameterJdbcTemplate jdbc) { this.jdbc=jdbc; }
    public int current(Context context,UUID loan) { return jdbc.queryForObject("SELECT coalesce(max(revision),0) FROM loan_closure_requests WHERE loan_id=:loan",context.parameters().addValue("loan",loan),Integer.class); }
    private static final String SELECT="""
            SELECT q.*,coalesce(d.verdict,v.verdict,'REQUESTED') AS status,v.id AS verification_id,v.reviewed_by,v.reviewed_at,v.reason AS verification_reason,
                   d.id AS decision_id,d.decided_by,d.decided_at,d.reason AS decision_reason
             FROM loan_closure_requests q LEFT JOIN loan_closure_verifications v ON v.request_id=q.id LEFT JOIN loan_closure_decisions d ON d.request_id=q.id
            """;
    private static Instant instant(java.sql.ResultSet rs,String name) throws java.sql.SQLException { var timestamp=rs.getTimestamp(name);return timestamp==null?null:timestamp.toInstant(); }
    public View get(Context context,UUID loan,UUID request) {
        return jdbc.query(SELECT+"WHERE q.loan_id=:loan AND q.id=:request",context.parameters().addValue("loan",loan).addValue("request",request),
                (rs,n)->new View(request,loan,rs.getInt("revision"),rs.getLong("loan_version"),rs.getString("financial_hash"),rs.getString("bank_closure_reference"),rs.getObject("bank_closure_date",java.time.LocalDate.class),
                        new MoneyAmount(rs.getBigDecimal("bank_outstanding_amount")),rs.getObject("requested_by",UUID.class),instant(rs,"requested_at"),rs.getString("reason"),rs.getString("status"),
                        rs.getObject("verification_id",UUID.class),rs.getObject("reviewed_by",UUID.class),instant(rs,"reviewed_at"),rs.getString("verification_reason"),rs.getObject("decision_id",UUID.class),
                        rs.getObject("decided_by",UUID.class),instant(rs,"decided_at"),rs.getString("decision_reason"),pins(context,request))).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public List<Proof> pins(Context context,UUID request) {
        return jdbc.query("SELECT p.evidence_id,p.sha256 FROM loan_closure_verification_evidence p WHERE p.request_id=:request ORDER BY p.evidence_id",context.parameters().addValue("request",request),
                (rs,n)->new Proof(rs.getObject(1,UUID.class),rs.getString(2)));
    }
    public void requirePending(Context context,UUID loan,UUID request,int revision) {
        var view=get(context,loan,request);
        if(view.revision()!=revision || current(context,loan)!=revision || !view.status().equals("REQUESTED")) { throw ApiException.conflict(); }
    }
    public Requested insert(Context context,Snapshot snapshot,Request body) {
        UUID id=UUID.randomUUID();int revision=body.expectedRequestRevision()+1;
        jdbc.update("""
                INSERT INTO loan_closure_requests(id,loan_id,revision,loan_version,financial_hash,bank_closure_reference,business_date,bank_closure_date,bank_outstanding_amount,requested_by,requested_at,reason)
                VALUES(:id,:loan,:revision,:version,:hash,:reference,:today,:date,:amount,:actorId,:now,:reason)
                """,context.parameters().addValue("id",id).addValue("loan",snapshot.id()).addValue("revision",revision).addValue("version",snapshot.version()).addValue("hash",snapshot.hash())
                .addValue("reference",body.bankClosureReference()).addValue("date",body.bankClosureDate()).addValue("amount",body.bankOutstandingAmount().value()).addValue("reason",body.reason()));
        return new Requested(id,snapshot.id(),revision,"REQUESTED");
    }
    public UUID verify(Context context,UUID request,Verify body) {
        UUID id=UUID.randomUUID();jdbc.update("""
                INSERT INTO loan_closure_verifications(id,request_id,verdict,bank_zero_confirmed,charges_settled,bank_reconciled,reviewed_by,reviewed_at,reason)
                VALUES(:id,:request,:verdict,:zero,:charges,:reconciled,:actorId,:now,:reason)
                """,context.parameters().addValue("id",id).addValue("request",request).addValue("verdict",body.verdict().name()).addValue("zero",body.bankZeroBalanceConfirmed())
                .addValue("charges",body.allChargesSettled()).addValue("reconciled",body.bankStatementReconciled()).addValue("reason",body.reason()));return id;
    }
    public void pin(Context context,UUID verification,UUID request,UUID evidence,String hash) {
        jdbc.update("INSERT INTO loan_closure_verification_evidence(verification_id,request_id,evidence_id,sha256) VALUES(:verification,:request,:evidence,:hash)",
                context.parameters().addValue("verification",verification).addValue("request",request).addValue("evidence",evidence).addValue("hash",hash));
    }
    public UUID decide(Context context,View view,Decide body) {
        UUID id=UUID.randomUUID();jdbc.update("""
                INSERT INTO loan_closure_decisions(id,request_id,loan_id,verification_id,verdict,bank_zero_confirmed,charges_settled,bank_reconciled,decided_by,decided_at,reason)
                VALUES(:id,:request,:loan,:verification,:verdict,:zero,:charges,:reconciled,:actorId,:now,:reason)
                """,context.parameters().addValue("id",id).addValue("request",view.requestId()).addValue("loan",view.loanId()).addValue("verification",view.verificationId())
                .addValue("verdict",body.verdict().name()).addValue("zero",body.bankZeroBalanceConfirmed()).addValue("charges",body.allChargesSettled()).addValue("reconciled",body.bankStatementReconciled()).addValue("reason",body.reason()));return id;
    }
    public PageResponse<View> history(Context context,UUID loan,int page,int size) {
        var parameters=context.parameters().addValue("loan",loan).addValue("size",size).addValue("offset",(long)page*size);
        var ids=jdbc.queryForList("SELECT id FROM loan_closure_requests WHERE loan_id=:loan ORDER BY revision DESC LIMIT :size OFFSET :offset",parameters,UUID.class);
        return new PageResponse<>(ids.stream().map(id->get(context,loan,id)).toList(),page,size,jdbc.queryForObject("SELECT count(*) FROM loan_closure_requests WHERE loan_id=:loan",parameters,Long.class));
    }
}
