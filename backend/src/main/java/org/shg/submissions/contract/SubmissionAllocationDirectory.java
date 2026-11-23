package org.shg.submissions.contract;

import java.time.LocalDate;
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
public class SubmissionAllocationDirectory {
    public record Source(UUID id,UUID draftId,UUID loanId,UUID revisionId,UUID verificationId,long draftVersion,
                         MoneyAmount amount,LocalDate paymentDate,List<Pin> proof) { }
    private final SubmissionRepository submissions;
    private final RepaymentWorkflowDirectory drafts;
    private final RepaymentLoanDirectory loans;
    public SubmissionAllocationDirectory(SubmissionRepository submissions,RepaymentWorkflowDirectory drafts,RepaymentLoanDirectory loans) {
        this.submissions=submissions;this.drafts=drafts;this.loans=loans;
    }
    public void requireRead(Context context,UUID id) { submissions.requirePermission(context,id,"REPAYMENT_VIEW"); }
    public void requireWrite(Context context,UUID id) { requireRead(context,id);submissions.requirePermission(context,id,"REPAYMENT_ALLOCATE"); }
    public Source eligible(Context context,UUID id,Long expectedVersion,boolean lock) {
        requireRead(context,id);var row=submissions.get(context,id);
        if(lock) { loans.lockCapture(row.loan());submissions.lockVerified(context,row,expectedVersion); }
        if(!row.currentRequest() || !"VERIFIED".equals(row.status()) || row.decision()==null
                || (expectedVersion!=null && row.draftVersion()!=expectedVersion)) {
            throw new ApiException(409,"VERIFIED_PAYMENT_REQUIRED","Allocation preparation requires the current verified payment and expected version.");
        }
        var revision=drafts.revision(context,row.draft(),row.revision());
        if(revision.captureContextChanged()) { throw new ApiException(409,"BANK_CONTEXT_CHANGED","Verified bank context no longer matches the loan."); }
        return new Source(id,row.draft(),row.loan(),row.revision(),row.decision().id(),row.draftVersion(),revision.facts().amount(),
                revision.facts().paymentDate(),submissions.proof(context,id));
    }
}
