package org.shg.closure.service;

import java.util.*;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.closure.api.LoanClosureController.*;
import org.shg.closure.repository.ClosureRepository;
import org.shg.loans.contract.LoanClosureDirectory;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class LoanClosureService {
    private final DataAccessGuard access;
    private final ClosureAccess authority;
    private final LoanClosureDirectory loans;
    private final ClosureRepository records;
    private final ClosureEvidenceTransactions evidence;
    private final IdempotencyStore idempotency;
    private final AuditWriter audit;
    public LoanClosureService(DataAccessGuard access,ClosureAccess authority,LoanClosureDirectory loans,ClosureRepository records,
            ClosureEvidenceTransactions evidence,IdempotencyStore idempotency,AuditWriter audit) {
        this.access=access;this.authority=authority;this.loans=loans;this.records=records;this.evidence=evidence;this.idempotency=idempotency;this.audit=audit;
    }
    private static void eligible(LoanClosureDirectory.Snapshot snapshot) {
        if(!snapshot.blockers().isEmpty()) { throw new ApiException(409,"CLOSURE_INELIGIBLE","Resolve the current closure eligibility blockers before proceeding."); }
    }
    private static void source(LoanClosureDirectory.Snapshot snapshot,View view) {
        eligible(snapshot);if(!snapshot.hash().equals(view.financialHash()) || snapshot.version()!=view.loanVersion()) {
            throw new ApiException(409,"CLOSURE_SOURCE_CHANGED","Financial or bank reconciliation facts changed; reject and request a fresh closure review."); }
    }
    private static void confirm(boolean zero,boolean charges,boolean reconciled) {
        if(!zero || !charges || !reconciled) { throw new ApiException(409,"BANK_CLOSURE_CONFIRMATION_REQUIRED","Confirm bank zero dues, settled charges and reconciliation against the closure evidence."); }
    }
    public Eligibility eligibility(UUID loan) {
        var context=access.current(false);authority.read(context,loan);var snapshot=loans.snapshot(context,loan,false);
        return new Eligibility(loan,snapshot.version(),snapshot.status(),snapshot.blockers(),snapshot.hash(),context.today());
    }
    public Requested request(UUID loan,String key,Request body) {
        var context=access.current(true);authority.request(context,loan);String operation="REQUEST_LOAN_CLOSURE:"+loan;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Requested.class);if(replay.isPresent()) { return replay.get(); }
        var snapshot=loans.snapshot(context,loan,true);eligible(snapshot);
        if(snapshot.version()!=body.expectedLoanVersion() || records.current(context,loan)!=body.expectedRequestRevision()) { throw ApiException.conflict(); }
        if(body.bankClosureDate().getYear()<1 || body.bankClosureDate().getYear()>9999 || body.bankClosureDate().isAfter(context.today())) { throw new IllegalArgumentException("Use the actual historical/current bank closure date."); }
        if(snapshot.latestActivityDate()!=null && body.bankClosureDate().isBefore(snapshot.latestActivityDate())) {
            throw new ApiException(409,"CLOSURE_DATE_BEFORE_ACTIVITY","Bank closure date cannot precede recorded official payment or bank booking/value dates."); }
        if(body.bankOutstandingAmount().value().signum()!=0) { throw new ApiException(409,"BANK_BALANCE_NOT_ZERO","A nonzero bank balance cannot be waived or written off through closure."); }
        var result=records.insert(context,snapshot,body);
        audit.appendChange(context.actor().userId(),"LOAN_CLOSURE_REQUESTED","LOAN",loan,body.reason(),Map.of("requestId",result.requestId(),"revision",result.revision(),"financialHash",snapshot.hash()));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public Changed verify(UUID loan,UUID request,String key,Verify body) {
        var context=access.current(true);authority.verify(context,loan);var view=records.get(context,loan,request);
        if(view.requestedBy().equals(context.actor().userId())) { throw new ApiException(403,"INDEPENDENT_CLOSURE_VERIFIER_REQUIRED","A different authorized staff member must verify the closure evidence."); }
        String operation="VERIFY_LOAN_CLOSURE:"+request;var replay=idempotency.replay(context.actor().userId(),operation,key,body,Changed.class);if(replay.isPresent()) { return replay.get(); }
        var snapshot=loans.snapshot(context,loan,true);records.requirePending(context,loan,request,body.expectedRequestRevision());
        boolean positive=body.verdict()==VerificationVerdict.VERIFIED;
        if(positive) { source(snapshot,view);confirm(body.bankZeroBalanceConfirmed(),body.allChargesSettled(),body.bankStatementReconciled()); }
        else if(!body.evidenceIds().isEmpty()) { throw new IllegalArgumentException("Rejected verification does not pin closure proof."); }
        var pins=positive?evidence.select(context,loan,request,body.evidenceIds()):List.<ClosureEvidenceTransactions.Pin>of();
        UUID event=records.verify(context,request,body);for(var pin:pins) { records.pin(context,event,request,pin.id(),pin.hash()); }
        var result=new Changed(event,request,body.verdict().name(),snapshot.status());
        audit.appendChange(context.actor().userId(),"LOAN_CLOSURE_VERIFICATION_"+body.verdict().name(),"LOAN",loan,body.reason(),Map.of("requestId",request,"verificationId",event,"evidenceCount",pins.size()));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public Changed decide(UUID loan,UUID request,String key,Decide body) {
        var context=access.current(true);authority.approve(context,loan);var view=records.get(context,loan,request);
        if(view.requestedBy().equals(context.actor().userId()) || context.actor().userId().equals(view.verifiedBy())) {
            throw new ApiException(403,"INDEPENDENT_CLOSURE_ADMIN_REQUIRED","Final Admin must differ from the requester and verifier."); }
        String operation="DECIDE_LOAN_CLOSURE:"+request;var replay=idempotency.replay(context.actor().userId(),operation,key,body,Changed.class);if(replay.isPresent()) { return replay.get(); }
        var snapshot=loans.snapshot(context,loan,true);
        if(view.revision()!=body.expectedRequestRevision() || records.current(context,loan)!=view.revision() || !view.status().equals("VERIFIED")) { throw ApiException.conflict(); }
        boolean positive=body.verdict()==Verdict.APPROVED;
        if(positive) {
            source(snapshot,view);confirm(body.bankZeroBalanceConfirmed(),body.allChargesSettled(),body.bankStatementReconciled());
            evidence.select(context,loan,request,view.evidence().stream().map(Proof::id).toList());
        }
        UUID event=records.decide(context,view,body);if(positive) { loans.close(context,loan,view.loanVersion()); }
        var result=new Changed(event,request,body.verdict().name(),positive?"CLOSED":snapshot.status());
        audit.appendChange(context.actor().userId(),"LOAN_CLOSURE_"+body.verdict().name(),"LOAN",loan,body.reason(),Map.of("requestId",request,"decisionId",event,"closed",positive));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public View get(UUID loan,UUID request) { var context=access.current(false);authority.read(context,loan);return records.get(context,loan,request); }
    public PageResponse<View> history(UUID loan,int page,int size) { var context=access.current(false);authority.read(context,loan);return records.history(context,loan,page,size); }
}
