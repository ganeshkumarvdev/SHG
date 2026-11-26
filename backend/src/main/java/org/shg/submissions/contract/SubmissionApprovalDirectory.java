package org.shg.submissions.contract;

import java.util.List;
import java.util.UUID;
import org.shg.attachments.contract.PaymentProofDirectory.Pin;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.loans.contract.RepaymentLoanDirectory;
import org.shg.repayments.contract.RepaymentWorkflowDirectory;
import org.shg.shared.error.ApiException;
import org.shg.shared.financial.MoneyAmount;
import org.shg.submissions.repository.SubmissionRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional(propagation=Propagation.MANDATORY)
public class SubmissionApprovalDirectory {
    public record Source(UUID id,UUID draftId,UUID loanId,UUID revisionId,UUID verificationId,MoneyAmount amount,List<Pin> proof) { }
    private final SubmissionRepository submissions;
    private final RepaymentWorkflowDirectory drafts;
    private final RepaymentLoanDirectory loans;
    public SubmissionApprovalDirectory(SubmissionRepository submissions,RepaymentWorkflowDirectory drafts,RepaymentLoanDirectory loans) {
        this.submissions=submissions;this.drafts=drafts;this.loans=loans;
    }
    public void requireRead(Context context,UUID id) { submissions.requirePermission(context,id,"REPAYMENT_VIEW"); }
    public void authorize(Context context,UUID id,boolean rejection) {
        requireRead(context,id);var source=submissions.get(context,id);
        if(rejection) { submissions.requirePermission(context,id,"REPAYMENT_REJECT"); }
        if(submissions.contributed(context,id) || (source.decision()!=null && source.decision().reviewedBy().equals(context.actor().userId()))) {
            throw new ApiException(403,"INDEPENDENT_ADMIN_REQUIRED","Final Admin must differ from payment contributors and the verifier.");
        }
    }
    public boolean reminderEligible(Context context,UUID id) {
        if(!submissions.hasPermission(context,id,"REPAYMENT_VIEW") || submissions.contributed(context,id)) { return false; }
        var source=submissions.get(context,id);
        return source.decision()==null || !source.decision().reviewedBy().equals(context.actor().userId());
    }
    public Source lock(Context context,UUID id,long version,boolean positive) {
        var row=submissions.get(context,id);loans.lockForCancellation(row.loan());submissions.lockVerified(context,row,version);
        if(!row.currentRequest() || !"VERIFIED".equals(row.status()) || row.decision()==null) { throw ApiException.conflict(); }
        var revision=drafts.revision(context,row.draft(),row.revision());
        if(positive && revision.captureContextChanged()) { throw new ApiException(409,"BANK_CONTEXT_CHANGED","Bank context changed after verification."); }
        return new Source(id,row.draft(),row.loan(),row.revision(),row.decision().id(),revision.facts().amount(),submissions.proof(context,id));
    }
    public long decided(Context context,Source source,String verdict) { return submissions.reviewed(context,source.draftId(),verdict); }
}
