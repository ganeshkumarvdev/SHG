package org.shg.reversals.service;

import java.util.Map;
import java.util.UUID;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.ledger.contract.PaymentReversalDirectory;
import org.shg.reversals.api.ReversalController.*;
import org.shg.reversals.repository.ReversalRepository;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class ReversalService {
    private final DataAccessGuard access;
    private final ReversalAccess authority;
    private final PaymentReversalDirectory ledger;
    private final ReversalRepository requests;
    private final ReversalEvidenceTransactions evidence;
    private final IdempotencyStore idempotency;
    private final AuditWriter audit;
    public ReversalService(DataAccessGuard access,ReversalAccess authority,PaymentReversalDirectory ledger,ReversalRepository requests,
            ReversalEvidenceTransactions evidence,IdempotencyStore idempotency,AuditWriter audit) {
        this.access=access;this.authority=authority;this.ledger=ledger;this.requests=requests;this.evidence=evidence;this.idempotency=idempotency;this.audit=audit;
    }
    public Requested request(UUID submission,String key,Request body) {
        var context=access.current(true);authority.write(context,submission);String operation="REQUEST_PAYMENT_REVERSAL:"+submission;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Requested.class);if(replay.isPresent()) { return replay.get(); }
        var source=ledger.lockAvailable(context,submission);
        if(!source.batchId().equals(body.originalBatchId()) || requests.current(context,submission)!=body.expectedRequestRevision() || requests.pending(context,submission)) { throw ApiException.conflict(); }
        var result=requests.insert(context,source,body);
        audit.appendChange(context.actor().userId(),"PAYMENT_REVERSAL_REQUESTED","REPAYMENT_SUBMISSION",submission,body.reason(),Map.of("requestId",result.requestId(),"originalBatchId",source.batchId(),"revision",result.revision()));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public Changed decide(UUID submission,UUID request,String key,Decide body) {
        var context=access.current(true);authority.write(context,submission);var visible=requests.get(context,submission,request);
        if(visible.requestedBy().equals(context.actor().userId())) { throw new ApiException(403,"INDEPENDENT_ADMIN_REQUIRED","Another authorized Admin must decide this reversal request."); }
        String operation="DECIDE_PAYMENT_REVERSAL:"+request;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Changed.class);if(replay.isPresent()) { return replay.get(); }
        requests.requirePending(context,submission,request,body.expectedRequestRevision());
        boolean positive=body.verdict()==Verdict.APPROVED;
        var source=positive?ledger.lockAvailable(context,submission):ledger.read(context,submission);
        if(positive && !body.bankReversalConfirmed()) { throw new ApiException(409,"BANK_REVERSAL_CONFIRMATION_REQUIRED","Confirm the supporting bank reversal/correction evidence."); }
        var pins=positive?evidence.select(context,submission,request,body.evidenceIds()):java.util.List.<ReversalEvidenceTransactions.Pin>of();
        if(!positive && !body.evidenceIds().isEmpty()) { throw new IllegalArgumentException("Rejection does not select posting proof"); }
        UUID decision=requests.decision(context,request,body);
        for(var pin:pins) { requests.pin(context,decision,request,pin.id(),pin.hash()); }
        UUID batch=positive?ledger.reverse(context,decision,source):null;
        var result=new Changed(decision,request,body.verdict().name(),batch);
        audit.appendChange(context.actor().userId(),"PAYMENT_REVERSAL_"+body.verdict().name(),"REPAYMENT_SUBMISSION",submission,body.reason(),
                Map.of("requestId",request,"decisionId",decision,"originalBatchId",source.batchId(),"posted",positive));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public PageResponse<View> history(UUID submission,int page,int size) { var context=access.current(false);authority.read(context,submission);return requests.history(context,submission,page,size); }
    public View get(UUID submission,UUID request) { var context=access.current(false);authority.read(context,submission);return requests.get(context,submission,request); }
    public CounterLedger ledger(UUID submission,UUID request) { var context=access.current(false);authority.read(context,submission);requests.get(context,submission,request);return requests.ledger(context,request); }
}
