package org.shg.submissions.contract;

import java.util.List;
import java.util.UUID;
import org.shg.attachments.contract.PaymentProofDirectory.Pin;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.contract.RepaymentLoanDirectory;
import org.shg.repayments.contract.RepaymentWorkflowDirectory;
import org.shg.shared.error.ApiException;
import org.shg.submissions.repository.SubmissionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class SubmissionReviewDirectory {
    public record Target(UUID id,UUID draftId,UUID loanId,UUID revisionId,UUID submittedBy) { }
    private final SubmissionRepository submissions;
    private final RepaymentLoanDirectory loans;
    private final RepaymentWorkflowDirectory drafts;
    public SubmissionReviewDirectory(SubmissionRepository submissions,RepaymentLoanDirectory loans,RepaymentWorkflowDirectory drafts) {
        this.submissions=submissions; this.loans=loans; this.drafts=drafts;
    }
    public Target authorize(Context context,UUID id,boolean rejection) {
        var row=submissions.get(context,id);
        submissions.requirePermission(context,id,"REPAYMENT_VIEW"); submissions.requirePermission(context,id,"REPAYMENT_VERIFY");
        if(rejection) { submissions.requirePermission(context,id,"REPAYMENT_REJECT"); }
        if(row.submittedBy().equals(context.actor().userId())) { throw new ApiException(403,"SELF_REVIEW_DENIED","The submitter cannot verify, return or reject their own payment."); }
        return new Target(id,row.draft(),row.loan(),row.revision(),row.submittedBy());
    }
    public List<Pin> lock(Context context,Target target,long version,boolean verifying) {
        loans.lockCapture(target.loanId()); var current=submissions.get(context,target.id()); submissions.lockPending(context,current,version);
        if(verifying && drafts.revision(context,target.draftId(),target.revisionId()).captureContextChanged()) {
            throw new ApiException(409,"BANK_CONTEXT_CHANGED","The submitted bank context changed and requires correction before verification.");
        }
        return submissions.proof(context,target.id());
    }
    public long reviewed(Context context,Target target,String verdict) { return submissions.reviewed(context,target.draftId(),verdict); }
}
