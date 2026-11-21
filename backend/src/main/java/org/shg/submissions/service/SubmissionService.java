package org.shg.submissions.service;

import java.util.Map;
import java.util.UUID;
import org.shg.attachments.contract.PaymentProofDirectory;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.loans.contract.RepaymentLoanDirectory;
import org.shg.repayments.contract.RepaymentWorkflowDirectory;
import org.shg.shared.api.PageResponse;
import org.shg.shared.error.ApiException;
import org.shg.shared.idempotency.IdempotencyStore;
import org.shg.submissions.api.SubmissionController.Submit;
import org.shg.submissions.api.SubmissionResponse;
import org.shg.submissions.api.SubmissionResponse.Changed;
import org.shg.submissions.repository.SubmissionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class SubmissionService {
    private final DataAccessGuard access;
    private final RepaymentWorkflowDirectory drafts;
    private final RepaymentLoanDirectory loans;
    private final PaymentProofDirectory proof;
    private final SubmissionRepository submissions;
    private final IdempotencyStore retries;
    private final AuditWriter audit;
    public SubmissionService(DataAccessGuard access,RepaymentWorkflowDirectory drafts,RepaymentLoanDirectory loans,
                             PaymentProofDirectory proof,SubmissionRepository submissions,IdempotencyStore retries,AuditWriter audit) {
        this.access=access; this.drafts=drafts; this.loans=loans; this.proof=proof; this.submissions=submissions; this.retries=retries; this.audit=audit;
    }
    public Changed submit(UUID draft,String key,Submit body) {
        var context=access.current(true); var visible=drafts.own(context,draft); String operation="SUBMIT_PAYMENT:"+draft;
        var replay=retries.replay(context.actor().userId(),operation,key,body,Changed.class); if(replay.isPresent()) { return replay.get(); }
        loans.lockCapture(visible.loanId()); var current=drafts.lockSubmission(draft,body.expectedVersion());
        var facts=drafts.revision(context,draft,current.revisionId());
        if(facts.captureContextChanged()) { throw new ApiException(409,"BANK_CONTEXT_CHANGED","Refresh the retained intake facts before submitting changed bank context."); }
        var pins=proof.select(context,draft,current.revisionId(),body.evidenceIds()); UUID id=UUID.randomUUID();
        submissions.insert(context,id,draft,current.loanId(),current.revisionId(),body.reason(),pins);
        var result=new Changed(id,draft,submissions.submitted(context,draft,id),"SUBMITTED",null);
        audit.appendChange(context.actor().userId(),"PAYMENT_SUBMITTED","REPAYMENT_SUBMISSION",id,body.reason(),
                Map.of("draftId",draft,"revisionId",current.revisionId(),"proof",pins));
        retries.complete(context.actor().userId(),operation,key,body,result); return result;
    }
    public SubmissionResponse get(UUID id) { return get(access.current(false),id); }
    private SubmissionResponse get(org.shg.authorization.service.DataAccessGuard.Context context,UUID id) {
        var row=submissions.get(context,id);
        return new SubmissionResponse(id,row.draft(),row.loan(),row.revision(),row.submittedBy(),row.submittedAt(),row.status(),row.draftVersion(),
                row.currentRequest(),drafts.revision(context,row.draft(),row.revision()),submissions.proof(context,id),row.decision());
    }
    public PageResponse<SubmissionResponse> list(UUID draft,String status,int page,int size) {
        var context=access.current(false);
        if(draft!=null) { drafts.read(context,draft); }
        var ids=submissions.ids(context,draft,status,page,size);
        return new PageResponse<>(ids.items().stream().map(id->get(context,id)).toList(),page,size,ids.totalElements());
    }
}
