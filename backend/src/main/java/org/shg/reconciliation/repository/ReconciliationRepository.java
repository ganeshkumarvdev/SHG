package org.shg.reconciliation.repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.reconciliation.api.ReconciliationController.*;
import org.shg.reconciliation.domain.BankStatementCsv;
import org.shg.reconciliation.domain.BankStatementCsv.Row;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class ReconciliationRepository {
    private static final String IMPORT_FIELDS="id,loan_id,revision,schema_version,period_from,period_to,original_name,source_hash,statement_reference,row_count,imported_by,imported_at,reason";
    private static final String TX="SELECT t.*,CASE WHEN EXISTS(SELECT 1 FROM active_bank_reconciliation_matches m WHERE m.transaction_id=t.id) THEN 'MATCHED' ELSE 'UNMATCHED' END AS status,"
            + "(SELECT coalesce(max(revision),0) FROM bank_reconciliation_matches WHERE transaction_id=t.id) AS match_revision";
    private final NamedParameterJdbcTemplate jdbc;
    private final String zone;
    public ReconciliationRepository(NamedParameterJdbcTemplate jdbc,@Value("${shg.business-zone:Asia/Kolkata}") String zone) { this.jdbc=jdbc;this.zone=zone; }
    private static Transaction tx(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Transaction(rs.getObject("id",UUID.class),rs.getString("external_transaction_id"),rs.getObject("booking_date",LocalDate.class),rs.getObject("value_date",LocalDate.class),
                rs.getString("kind"),new MoneyAmount(rs.getBigDecimal("amount")),rs.getString("currency"),rs.getString("bank_reference"),rs.getObject("original_import_id",UUID.class),rs.getString("status"),rs.getInt("match_revision"));
    }
    private static Import imported(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Import(rs.getObject("id",UUID.class),rs.getObject("loan_id",UUID.class),rs.getInt("revision"),rs.getString("schema_version"),rs.getObject("period_from",LocalDate.class),rs.getObject("period_to",LocalDate.class),
                rs.getString("original_name"),rs.getString("source_hash"),rs.getString("statement_reference"),rs.getInt("row_count"),rs.getObject("imported_by",UUID.class),rs.getTimestamp("imported_at").toInstant(),rs.getString("reason"));
    }
    public int currentImport(Context context,UUID loan) { return jdbc.queryForObject("SELECT coalesce(max(revision),0) FROM bank_statement_imports WHERE loan_id=:loan",context.parameters().addValue("loan",loan),Integer.class); }
    public boolean sameFile(Context context,UUID loan,String hash) { return Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM bank_statement_imports WHERE loan_id=:loan AND source_hash=:hash)",context.parameters().addValue("loan",loan).addValue("hash",hash),Boolean.class)); }
    public Transaction existing(Context context,UUID loan,String external) {
        return jdbc.query(TX+" FROM bank_statement_transactions t WHERE t.loan_id=:loan AND t.external_transaction_id=:external",context.parameters().addValue("loan",loan).addValue("external",external),(rs,n)->tx(rs)).stream().findFirst().orElse(null);
    }
    public static boolean identical(Transaction known,Row row) {
        return known.transactionId().equals(row.transactionId()) && known.bookingDate().equals(row.bookingDate()) && known.valueDate().equals(row.valueDate())
                && known.kind().equals(row.kind()) && known.amount().value().compareTo(row.amount().value())==0 && known.currency().equals(row.currency()) && Objects.equals(known.reference(),row.reference());
    }
    public Imported insert(Context context,UUID loan,UUID approval,BankStatementCsv.Parsed file,ImportMeta meta) {
        UUID id=UUID.randomUUID();int newCount=0,duplicates=0,revision=meta.expectedImportRevision()+1;
        jdbc.update("""
                INSERT INTO bank_statement_imports(id,loan_id,loan_approval_id,revision,period_from,period_to,original_name,source_bytes,source_hash,
                  statement_reference,bank_identity_confirmed,row_count,imported_by,imported_at,business_date,reason)
                VALUES (:id,:loan,:approval,:revision,:from,:to,:name,:data,:hash,:reference,true,:count,:actorId,:now,:today,:reason)
                """,context.parameters().addValue("id",id).addValue("loan",loan).addValue("approval",approval).addValue("revision",revision).addValue("from",meta.periodFrom()).addValue("to",meta.periodTo())
                .addValue("name",file.name()).addValue("data",file.bytes(),java.sql.Types.BINARY).addValue("hash",file.hash()).addValue("reference",meta.statementReference()).addValue("count",file.rows().size()).addValue("reason",meta.reason()));
        for(Row row:file.rows()) {
            Transaction known=existing(context,loan,row.transactionId());UUID transaction;
            if(known==null) {
                transaction=UUID.randomUUID();newCount++;
                jdbc.update("""
                        INSERT INTO bank_statement_transactions(id,loan_id,external_transaction_id,booking_date,value_date,kind,amount,currency,bank_reference,original_import_id,original_row_number)
                        VALUES (:id,:loan,:external,:booking,:value,:kind,:amount,:currency,:reference,:import,:row)
                        """,context.parameters().addValue("id",transaction).addValue("loan",loan).addValue("external",row.transactionId()).addValue("booking",row.bookingDate()).addValue("value",row.valueDate())
                        .addValue("kind",row.kind()).addValue("amount",row.amount().value()).addValue("currency",row.currency()).addValue("reference",row.reference()).addValue("import",id).addValue("row",row.number()));
            } else {
                if(!identical(known,row)) { throw conflict(); }transaction=known.id();duplicates++;
            }
            jdbc.update("INSERT INTO bank_statement_import_rows(import_id,loan_id,row_number,transaction_id) VALUES (:import,:loan,:row,:transaction)",
                    context.parameters().addValue("import",id).addValue("loan",loan).addValue("row",row.number()).addValue("transaction",transaction));
        }
        return new Imported(id,loan,revision,file.rows().size(),newCount,duplicates);
    }
    public static ApiException conflict() { return new ApiException(409,"BANK_TRANSACTION_ID_CONFLICT","An existing bank transaction ID has different facts. Resolve the bank source; existing facts will not be overwritten."); }
    public Import getImport(Context context,UUID loan,UUID id) {
        return jdbc.query("SELECT "+IMPORT_FIELDS+" FROM bank_statement_imports WHERE loan_id=:loan AND id=:id",context.parameters().addValue("loan",loan).addValue("id",id),(rs,n)->imported(rs)).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public PageResponse<Import> imports(Context context,UUID loan,int page,int size) {
        var params=context.parameters().addValue("loan",loan).addValue("size",size).addValue("offset",(long)page*size);
        return new PageResponse<>(jdbc.query("SELECT "+IMPORT_FIELDS+" FROM bank_statement_imports WHERE loan_id=:loan ORDER BY revision DESC LIMIT :size OFFSET :offset",params,(rs,n)->imported(rs)),page,size,
                jdbc.queryForObject("SELECT count(*) FROM bank_statement_imports WHERE loan_id=:loan",params,Long.class));
    }
    public PageResponse<Transaction> transactions(Context context,UUID loan,boolean unmatched,int page,int size) {
        var params=context.parameters().addValue("loan",loan).addValue("size",size).addValue("offset",(long)page*size);String where=" FROM bank_statement_transactions t WHERE t.loan_id=:loan";
        if(unmatched) { where+=" AND NOT EXISTS(SELECT 1 FROM active_bank_reconciliation_matches m WHERE m.transaction_id=t.id)"; }
        return new PageResponse<>(jdbc.query(TX+where+" ORDER BY t.booking_date,t.external_transaction_id,t.id LIMIT :size OFFSET :offset",params,(rs,n)->tx(rs)),page,size,jdbc.queryForObject("SELECT count(*)"+where,params,Long.class));
    }
    public PageResponse<StatementRow> rows(Context context,UUID loan,UUID sourceImport,int page,int size) {
        getImport(context,loan,sourceImport);var params=context.parameters().addValue("loan",loan).addValue("import",sourceImport).addValue("size",size).addValue("offset",(long)page*size);
        var items=jdbc.query(TX+",r.row_number AS source_row FROM bank_statement_transactions t JOIN bank_statement_import_rows r ON r.transaction_id=t.id AND r.loan_id=t.loan_id"
                +" WHERE r.import_id=:import AND t.loan_id=:loan ORDER BY r.row_number LIMIT :size OFFSET :offset",params,(rs,n)->new StatementRow(rs.getInt("source_row"),tx(rs)));
        return new PageResponse<>(items,page,size,jdbc.queryForObject("SELECT count(*) FROM bank_statement_import_rows WHERE import_id=:import AND loan_id=:loan",params,Long.class));
    }
    public Transaction transaction(Context context,UUID loan,UUID id,boolean lock) {
        return jdbc.query(TX+" FROM bank_statement_transactions t WHERE t.loan_id=:loan AND t.id=:id"+(lock?" FOR UPDATE OF t":""),context.parameters().addValue("loan",loan).addValue("id",id),(rs,n)->tx(rs)).stream().findFirst().orElseThrow(ApiException::missing);
    }
    public UUID importer(Context context,UUID importId) { return jdbc.queryForObject("SELECT imported_by FROM bank_statement_imports WHERE id=:id",context.parameters().addValue("id",importId),UUID.class); }
    public Matched match(Context context,UUID loan,Transaction transaction,MatchBody body) {
        UUID id=UUID.randomUUID();int revision=transaction.currentMatchRevision()+1;
        jdbc.update("""
                INSERT INTO bank_reconciliation_matches(id,transaction_id,loan_id,kind,amount,currency,payment_batch_id,reversal_batch_id,revision,bank_evidence_confirmed,matched_by,matched_at,reason)
                VALUES (:id,:transaction,:loan,:kind,:amount,:currency,:payment,:reversal,:revision,true,:actorId,:now,:reason)
                """,context.parameters().addValue("id",id).addValue("transaction",transaction.id()).addValue("loan",loan).addValue("kind",transaction.kind()).addValue("amount",transaction.amount().value()).addValue("currency",transaction.currency())
                .addValue("payment",transaction.kind().equals("PAYMENT")?body.eventId():null,java.sql.Types.OTHER).addValue("reversal",transaction.kind().equals("PAYMENT_REVERSAL")?body.eventId():null,java.sql.Types.OTHER)
                .addValue("revision",revision).addValue("reason",body.reason()));return new Matched(id,transaction.id(),revision,"MATCHED");
    }
    private static Match matchRow(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Match(rs.getObject("id",UUID.class),rs.getObject("transaction_id",UUID.class),rs.getObject("event_id",UUID.class),rs.getString("kind"),rs.getInt("revision"),rs.getObject("matched_by",UUID.class),rs.getTimestamp("matched_at").toInstant(),
                rs.getString("reason"),rs.getObject("unlink_id")==null?"MATCHED":"UNMATCHED",rs.getObject("unlinked_by",UUID.class),rs.getTimestamp("unlinked_at")==null?null:rs.getTimestamp("unlinked_at").toInstant(),rs.getString("unlink_reason"));
    }
    private static final String MATCH="SELECT m.*,coalesce(m.payment_batch_id,m.reversal_batch_id) AS event_id,u.id AS unlink_id,u.unlinked_by,u.unlinked_at,u.reason AS unlink_reason FROM bank_reconciliation_matches m LEFT JOIN bank_reconciliation_unlinks u ON u.match_id=m.id ";
    public PageResponse<Match> matches(Context context,UUID loan,UUID transaction,int page,int size) {
        var params=context.parameters().addValue("loan",loan).addValue("transaction",transaction).addValue("size",size).addValue("offset",(long)page*size);
        String where="WHERE m.loan_id=:loan AND m.transaction_id=:transaction";
        return new PageResponse<>(jdbc.query(MATCH+where+" ORDER BY m.revision DESC LIMIT :size OFFSET :offset",params,(rs,n)->matchRow(rs)),page,size,
                jdbc.queryForObject("SELECT count(*) FROM bank_reconciliation_matches m "+where,params,Long.class));
    }
    public Match match(Context context,UUID loan,UUID transaction,UUID id) {
        return jdbc.query(MATCH+"WHERE m.loan_id=:loan AND m.transaction_id=:transaction AND m.id=:id",context.parameters().addValue("loan",loan).addValue("transaction",transaction).addValue("id",id),(rs,n)->matchRow(rs))
                .stream().findFirst().orElseThrow(ApiException::missing);
    }
    public Unmatched unlink(Context context,UUID match,String reason) {
        UUID id=UUID.randomUUID();jdbc.update("INSERT INTO bank_reconciliation_unlinks(id,match_id,reason,unlinked_by,unlinked_at) VALUES (:id,:match,:reason,:actorId,:now)",context.parameters().addValue("id",id).addValue("match",match).addValue("reason",reason));return new Unmatched(id,match,"UNMATCHED");
    }
    private static String decimal(BigDecimal value) { return value.setScale(2).toPlainString(); }
    public Summary summary(Context context,UUID loan,LocalDate from,LocalDate to) {
        var params=context.parameters().addValue("loan",loan).addValue("from",from).addValue("to",to).addValue("zone",zone);
        var bank=jdbc.queryForMap("""
                SELECT count(*) AS total,count(*) FILTER(WHERE NOT EXISTS(SELECT 1 FROM active_bank_reconciliation_matches m WHERE m.transaction_id=t.id)) AS unmatched,
                  coalesce(sum(CASE WHEN t.kind='PAYMENT' THEN t.amount ELSE -t.amount END),0) AS net
                  FROM bank_statement_transactions t WHERE t.loan_id=:loan AND t.booking_date BETWEEN :from AND :to
                """,params);
        String date="coalesce(e.payment_date,CAST(e.posted_at AT TIME ZONE :zone AS DATE))";
        var internal=jdbc.queryForMap("SELECT count(*) AS total,count(*) FILTER(WHERE NOT EXISTS(SELECT 1 FROM active_bank_reconciliation_matches m WHERE m.loan_id=e.loan_id AND m.kind=e.kind AND coalesce(m.payment_batch_id,m.reversal_batch_id)=e.event_id)) AS unmatched,"
                +"coalesce(sum(CASE WHEN e.kind='PAYMENT' THEN e.amount ELSE -e.amount END),0) AS net FROM reconciliation_ledger_events e WHERE e.loan_id=:loan AND "+date+" BETWEEN :from AND :to",params);
        long timing=jdbc.queryForObject("SELECT count(*) FROM active_bank_reconciliation_matches m JOIN bank_statement_transactions t ON t.id=m.transaction_id JOIN reconciliation_ledger_events e ON e.loan_id=m.loan_id AND e.kind=m.kind AND e.event_id=coalesce(m.payment_batch_id,m.reversal_batch_id)"
                +" WHERE m.loan_id=:loan AND ((t.booking_date BETWEEN :from AND :to) <> ("+date+" BETWEEN :from AND :to))",params,Long.class);
        long bankCount=((Number)bank.get("total")).longValue(),internalCount=((Number)internal.get("total")).longValue(),unmatchedBank=((Number)bank.get("unmatched")).longValue(),unmatchedInternal=((Number)internal.get("unmatched")).longValue();
        BigDecimal bankNet=(BigDecimal)bank.get("net"),internalNet=(BigDecimal)internal.get("net");
        String status=bankCount+internalCount==0?"NO_DATA":unmatchedBank+unmatchedInternal>0?"UNMATCHED":timing>0?"PAYMENTS_MATCHED_WITH_TIMING_DIFFERENCES":"PAYMENTS_MATCHED_ONLY";
        return new Summary(loan,from,to,bankCount,unmatchedBank,internalCount,unmatchedInternal,timing,decimal(bankNet),decimal(internalNet),decimal(bankNet.subtract(internalNet)),status,false);
    }
}
