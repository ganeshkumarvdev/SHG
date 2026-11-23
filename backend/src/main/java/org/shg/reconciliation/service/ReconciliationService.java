package org.shg.reconciliation.service;

import java.time.LocalDate;
import java.util.*;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.ledger.contract.LedgerReconciliationDirectory;
import org.shg.loans.contract.LoanReconciliationDirectory;
import org.shg.reconciliation.api.ReconciliationController.*;
import org.shg.reconciliation.domain.BankStatementCsv;
import org.shg.reconciliation.repository.ReconciliationRepository;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service @Transactional
public class ReconciliationService {
    private record Fingerprint(ImportMeta meta,String name,String hash) { }
    private final DataAccessGuard access;
    private final AdministrationGuard admin;
    private final LoanReconciliationDirectory loans;
    private final LedgerReconciliationDirectory ledger;
    private final BankStatementCsv csv;
    private final ReconciliationRepository records;
    private final AuditWriter audit;
    private final IdempotencyStore idempotency;
    public ReconciliationService(DataAccessGuard access,AdministrationGuard admin,LoanReconciliationDirectory loans,LedgerReconciliationDirectory ledger,
            BankStatementCsv csv,ReconciliationRepository records,AuditWriter audit,IdempotencyStore idempotency) {
        this.access=access;this.admin=admin;this.loans=loans;this.ledger=ledger;this.csv=csv;this.records=records;this.audit=audit;this.idempotency=idempotency;
    }
    private void read(Context context,UUID loan) { loans.read(context,loan); }
    private void write(Context context,UUID loan) { admin.require("RECONCILIATION_MANAGE",false);read(context,loan); }
    private static void range(Context context,LocalDate from,LocalDate to) {
        if(from==null || to==null || from.getYear()<1 || to.getYear()<1 || from.isAfter(to) || to.isAfter(context.today())) { throw new IllegalArgumentException("Use a valid historical/current statement period"); }
    }
    private static void meta(Context context,ImportMeta meta) {
        range(context,meta.periodFrom(),meta.periodTo());
        if(!meta.bankIdentityConfirmed()) { throw new ApiException(409,"BANK_LOAN_IDENTITY_REQUIRED","Confirm that the source statement belongs to this bank loan before import."); }
    }
    private Preview inspect(Context context,UUID loan,BankStatementCsv.Parsed file,ImportMeta meta) {
        int current=records.currentImport(context,loan),fresh=0,duplicates=0;var conflicts=new ArrayList<Conflict>();
        if(current!=meta.expectedImportRevision()) { conflicts.add(new Conflict(0,"IMPORT_REVISION_CHANGED")); }
        if(records.sameFile(context,loan,file.hash())) { conflicts.add(new Conflict(0,"STATEMENT_ALREADY_IMPORTED")); }
        for(var row:file.rows()) {
            if(row.bookingDate().isBefore(meta.periodFrom()) || row.bookingDate().isAfter(meta.periodTo())) { throw new ApiException(400,"BANK_PERIOD_MISMATCH","Record "+row.number()+" has a booking date outside the statement period."); }
            var known=records.existing(context,loan,row.transactionId());
            if(known==null) { fresh++; }else if(ReconciliationRepository.identical(known,row)) { duplicates++; }else { conflicts.add(new Conflict(row.number(),"BANK_TRANSACTION_ID_CONFLICT")); }
        }
        return new Preview(loan,BankStatementCsv.SCHEMA,current,file.rows().size(),fresh,duplicates,conflicts.isEmpty(),List.copyOf(conflicts));
    }
    public void requireRead(UUID loan) { read(access.current(false),loan); }
    public Preview preview(UUID loan,MultipartFile part,ImportMeta meta) {
        var context=access.current(false);write(context,loan);loans.approved(context,loan,false);meta(context,meta);return inspect(context,loan,csv.parse(part),meta);
    }
    public Imported importStatement(UUID loan,MultipartFile part,ImportMeta meta,String key) {
        var context=access.current(true);write(context,loan);var file=csv.parse(part);var fingerprint=new Fingerprint(meta,file.name(),file.hash());String operation="IMPORT_BANK_STATEMENT:"+loan;
        var replay=idempotency.replay(context.actor().userId(),operation,key,fingerprint,Imported.class);if(replay.isPresent()) { return replay.get(); }
        UUID approval=loans.approved(context,loan,true);meta(context,meta);var preview=inspect(context,loan,file,meta);
        if(!preview.canImport()) {
            if(preview.conflicts().stream().anyMatch(c->c.code().equals("BANK_TRANSACTION_ID_CONFLICT"))) { throw ReconciliationRepository.conflict(); }
            throw new ApiException(409,preview.conflicts().get(0).code(),"Reload import history or select a source that has not already been imported.");
        }
        var result=records.insert(context,loan,approval,file,meta);
        audit.appendChange(context.actor().userId(),"BANK_STATEMENT_IMPORTED","LOAN",loan,meta.reason(),Map.of("importId",result.importId(),"revision",result.revision(),"sourceHash",file.hash(),"rows",result.rows(),"newTransactions",result.newTransactions(),"duplicateTransactions",result.duplicateTransactions()));
        idempotency.complete(context.actor().userId(),operation,key,fingerprint,result);return result;
    }
    public PageResponse<Import> imports(UUID loan,int page,int size) { var context=access.current(false);read(context,loan);return records.imports(context,loan,page,size); }
    public Import getImport(UUID loan,UUID id) { var context=access.current(false);read(context,loan);return records.getImport(context,loan,id); }
    public PageResponse<StatementRow> rows(UUID loan,UUID id,int page,int size) { var context=access.current(false);read(context,loan);return records.rows(context,loan,id,page,size); }
    public PageResponse<Transaction> transactions(UUID loan,boolean unmatched,int page,int size) { var context=access.current(false);read(context,loan);return records.transactions(context,loan,unmatched,page,size); }
    public PageResponse<LedgerReconciliationDirectory.Candidate> candidates(UUID loan,UUID transaction,int page,int size) {
        var context=access.current(false);read(context,loan);var row=records.transaction(context,loan,transaction,false);
        return ledger.candidates(context,loan,row.kind(),row.amount(),row.reference(),row.transactionId(),row.valueDate(),page,size);
    }
    public Matched match(UUID loan,UUID transaction,String key,MatchBody body) {
        var context=access.current(true);write(context,loan);var visible=records.transaction(context,loan,transaction,false);
        if(records.importer(context,visible.originalImportId()).equals(context.actor().userId())) { throw new ApiException(403,"INDEPENDENT_RECONCILER_REQUIRED","A different Admin must match facts staged by their original importer."); }
        String operation="MATCH_BANK_TRANSACTION:"+transaction;var replay=idempotency.replay(context.actor().userId(),operation,key,body,Matched.class);if(replay.isPresent()) { return replay.get(); }
        loans.approved(context,loan,true);var row=records.transaction(context,loan,transaction,true);
        if(row.currentMatchRevision()!=body.expectedMatchRevision() || !row.status().equals("UNMATCHED")) { throw ApiException.conflict(); }
        if(!body.bankEvidenceConfirmed()) { throw new ApiException(409,"BANK_MATCH_CONFIRMATION_REQUIRED","Confirm the bank source, loan identity, dates and references before matching."); }
        var event=ledger.require(context,loan,row.kind(),body.eventId());
        if(event.amount().value().compareTo(row.amount().value())!=0 || !event.currency().equals(row.currency())) { throw new ApiException(409,"BANK_AMOUNT_MISMATCH","Match one same-loan event with exactly the same kind, amount and currency; do not adjust the ledger."); }
        var result=records.match(context,loan,row,body);
        audit.appendChange(context.actor().userId(),"BANK_TRANSACTION_MATCHED","LOAN",loan,body.reason(),Map.of("matchId",result.matchId(),"transactionId",transaction,"eventId",event.id(),"kind",event.kind(),"revision",result.revision()));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public PageResponse<Match> matches(UUID loan,UUID transaction,int page,int size) { var context=access.current(false);read(context,loan);records.transaction(context,loan,transaction,false);return records.matches(context,loan,transaction,page,size); }
    public Unmatched unlink(UUID loan,UUID transaction,UUID match,String key,UnmatchBody body) {
        var context=access.current(true);write(context,loan);records.transaction(context,loan,transaction,false);String operation="UNLINK_BANK_MATCH:"+match;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Unmatched.class);if(replay.isPresent()) { return replay.get(); }
        loans.approved(context,loan,true);var row=records.transaction(context,loan,transaction,true);var linked=records.match(context,loan,transaction,match);
        if(!linked.status().equals("MATCHED") || linked.revision()!=body.expectedMatchRevision() || row.currentMatchRevision()!=linked.revision()) { throw ApiException.conflict(); }
        var result=records.unlink(context,match,body.reason());
        audit.appendChange(context.actor().userId(),"BANK_MATCH_UNLINKED","LOAN",loan,body.reason(),Map.of("matchId",match,"unlinkId",result.unlinkId(),"transactionId",transaction));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public PageResponse<LedgerReconciliationDirectory.Event> unmatchedEvents(UUID loan,LocalDate from,LocalDate to,int page,int size) {
        var context=access.current(false);read(context,loan);range(context,from,to);return ledger.unmatched(context,loan,from,to,page,size);
    }
    public Summary summary(UUID loan,LocalDate from,LocalDate to) { var context=access.current(false);read(context,loan);range(context,from,to);return records.summary(context,loan,from,to); }
}
