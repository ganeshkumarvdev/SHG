package org.shg.ledger.contract;

import java.time.LocalDate;
import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class LedgerReconciliationDirectory {
    public record Event(UUID id,UUID submissionId,String kind,MoneyAmount amount,String currency,LocalDate eventDate,String dateBasis,String reference,boolean originalReversed) { }
    public record Candidate(Event event,boolean referenceMatches,boolean valueDateMatches,UUID alreadyMatchedTransactionId) { }
    private static final String DATE="coalesce(e.payment_date,CAST(e.posted_at AT TIME ZONE :zone AS DATE))";
    private final NamedParameterJdbcTemplate jdbc;
    private final String zone;
    public LedgerReconciliationDirectory(NamedParameterJdbcTemplate jdbc,@Value("${shg.business-zone:Asia/Kolkata}") String zone) { this.jdbc=jdbc;this.zone=zone; }
    private Event row(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Event(rs.getObject("event_id",UUID.class),rs.getObject("submission_id",UUID.class),rs.getString("kind"),new MoneyAmount(rs.getBigDecimal("amount")),rs.getString("currency"),
                rs.getObject("event_date",LocalDate.class),rs.getString("date_basis"),rs.getString("bank_reference"),rs.getBoolean("original_reversed"));
    }
    public Event require(Context context,UUID loan,String kind,UUID id) {
        return jdbc.query("SELECT e.*,"+DATE+" AS event_date FROM reconciliation_ledger_events e WHERE e.loan_id=:loan AND e.kind=:kind AND e.event_id=:id",
                context.parameters().addValue("zone",zone).addValue("loan",loan).addValue("kind",kind).addValue("id",id),(rs,n)->row(rs)).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public PageResponse<Candidate> candidates(Context context,UUID loan,String kind,MoneyAmount amount,String reference,String transactionId,LocalDate valueDate,int page,int size) {
        var params=context.parameters().addValue("zone",zone).addValue("loan",loan).addValue("kind",kind).addValue("amount",amount.value())
                .addValue("reference",reference==null?"":reference).addValue("transaction",transactionId).addValue("valueDate",valueDate).addValue("size",size).addValue("offset",(long)page*size);
        String where=" FROM reconciliation_ledger_events e WHERE e.loan_id=:loan AND e.kind=:kind AND e.amount=:amount";
        var items=jdbc.query("SELECT e.*,"+DATE+" AS event_date,((:reference<>'' AND e.bank_reference=:reference) OR e.bank_reference=:transaction) AS reference_matches,"
                + "("+DATE+"=:valueDate) AS date_matches,(SELECT m.transaction_id FROM active_bank_reconciliation_matches m WHERE m.loan_id=e.loan_id AND m.kind=e.kind AND coalesce(m.payment_batch_id,m.reversal_batch_id)=e.event_id) AS matched_transaction"
                +where+" ORDER BY reference_matches DESC NULLS LAST,date_matches DESC,event_date,e.event_id LIMIT :size OFFSET :offset",params,
                (rs,n)->new Candidate(row(rs),rs.getBoolean("reference_matches"),rs.getBoolean("date_matches"),rs.getObject("matched_transaction",UUID.class)));
        return new PageResponse<>(items,page,size,jdbc.queryForObject("SELECT count(*)"+where,params,Long.class));
    }
    public PageResponse<Event> unmatched(Context context,UUID loan,LocalDate from,LocalDate to,int page,int size) {
        var params=context.parameters().addValue("zone",zone).addValue("loan",loan).addValue("from",from).addValue("to",to).addValue("size",size).addValue("offset",(long)page*size);
        String where=" FROM reconciliation_ledger_events e WHERE e.loan_id=:loan AND "+DATE+" BETWEEN :from AND :to AND NOT EXISTS(SELECT 1 FROM active_bank_reconciliation_matches m WHERE m.loan_id=e.loan_id AND m.kind=e.kind AND coalesce(m.payment_batch_id,m.reversal_batch_id)=e.event_id)";
        return new PageResponse<>(jdbc.query("SELECT e.*,"+DATE+" AS event_date"+where+" ORDER BY event_date,e.event_id LIMIT :size OFFSET :offset",params,(rs,n)->row(rs)),page,size,
                jdbc.queryForObject("SELECT count(*)"+where,params,Long.class));
    }
}
