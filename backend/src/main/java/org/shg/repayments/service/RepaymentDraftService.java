package org.shg.repayments.service;

import java.util.Map;
import java.util.UUID;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.loans.contract.RepaymentLoanDirectory;
import org.shg.repayments.api.RepaymentDraftController.*;
import org.shg.repayments.api.RepaymentDraftResponse;
import org.shg.repayments.api.RepaymentDraftResponse.*;
import org.shg.repayments.domain.RepaymentFacts;
import org.shg.repayments.repository.RepaymentDraftRepository;
import org.shg.shared.api.PageResponse;
import org.shg.shared.idempotency.IdempotencyStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class RepaymentDraftService {
    private final DataAccessGuard access;
    private final RepaymentLoanDirectory loans;
    private final RepaymentDraftRepository drafts;
    private final IdempotencyStore idempotency;
    private final AuditWriter audit;
    public RepaymentDraftService(DataAccessGuard access, RepaymentLoanDirectory loans, RepaymentDraftRepository drafts,
                                 IdempotencyStore idempotency, AuditWriter audit) {
        this.access=access; this.loans=loans; this.drafts=drafts; this.idempotency=idempotency; this.audit=audit;
    }
    public Changed create(UUID loan, String key, Create body) {
        var context=access.current(true); loans.requireRecord(context,loan); String operation="REPAYMENT_DRAFT:"+loan;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Changed.class);
        if (replay.isPresent()) { return replay.get(); }
        var snapshot=loans.lockCapture(loan); body.facts().validateAmount(); UUID draft=UUID.randomUUID(),revision=UUID.randomUUID();
        drafts.create(context,draft,loan); drafts.insertRevision(context,revision,draft,1,snapshot,body.facts(),body.reason());
        var result=new Changed(draft,revision,1,drafts.attach(context,draft,revision),"DRAFT");
        audit.appendChange(context.actor().userId(),"REPAYMENT_DRAFT_CREATED","REPAYMENT_DRAFT",draft,body.reason(),safe(loan,revision,body.facts()));
        idempotency.complete(context.actor().userId(),operation,key,body,result); return result;
    }
    public Changed revise(UUID id, String key, Revise body) {
        var context=access.current(true); var visible=drafts.requireEditable(context,id); String operation="REPAYMENT_REVISE:"+id;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Changed.class);
        if (replay.isPresent()) { return replay.get(); }
        var snapshot=loans.lockCapture(visible.loan()); var current=drafts.lockForCorrection(id,body.expectedVersion()); body.facts().validateAmount();
        UUID revision=UUID.randomUUID(); int number=current.revision()+1;
        drafts.insertRevision(context,revision,id,number,snapshot,body.facts(),body.reason());
        var result=new Changed(id,revision,number,drafts.attach(context,id,revision),"DRAFT");
        audit.appendChange(context.actor().userId(),"REPAYMENT_DRAFT_REVISED","REPAYMENT_DRAFT",id,body.reason(),safe(visible.loan(),revision,body.facts()));
        idempotency.complete(context.actor().userId(),operation,key,body,result); return result;
    }
    public Changed cancel(UUID id, String key, Cancel body) {
        var context=access.current(true); var visible=drafts.require(context,id,true); String operation="REPAYMENT_CANCEL:"+id;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Changed.class);
        if (replay.isPresent()) { return replay.get(); }
        loans.lockForCancellation(visible.loan()); var current=drafts.lockForCorrection(id,body.expectedVersion());
        var result=new Changed(id,current.revisionId(),current.revision(),drafts.cancel(context,id,body.reason()),"CANCELLED");
        audit.appendChange(context.actor().userId(),"REPAYMENT_DRAFT_CANCELLED","REPAYMENT_DRAFT",id,body.reason(),Map.of("revisionId",current.revisionId()));
        idempotency.complete(context.actor().userId(),operation,key,body,result); return result;
    }
    private static Map<String,Object> safe(UUID loan, UUID revision, RepaymentFacts facts) {
        return Map.of("loanId",loan,"revisionId",revision,"amount",facts.amount(),"paymentDate",facts.paymentDate());
    }
    public PageResponse<RepaymentDraftResponse> list(UUID loan,int page,int size) {
        var context=access.current(false); if(loan!=null) { loans.requireRead(context,loan); } return drafts.list(context,loan,page,size);
    }
    public RepaymentDraftResponse get(UUID id) { return drafts.get(access.current(false),id); }
    public PageResponse<Revision> revisions(UUID id,int page,int size) { return drafts.revisions(access.current(false),id,page,size); }
    public Revision revision(UUID id,UUID revision) { return drafts.revision(access.current(false),id,revision); }
}
