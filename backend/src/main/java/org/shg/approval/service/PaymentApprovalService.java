package org.shg.approval.service;

import java.util.Map;
import java.util.UUID;
import org.shg.allocations.contract.AllocationApprovalDirectory;
import org.shg.approval.api.PaymentApprovalController.*;
import org.shg.approval.repository.PaymentApprovalRepository;
import org.shg.attachments.contract.PaymentProofDirectory;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.ledger.contract.PaymentPostingDirectory;
import org.shg.loans.contract.LoanAllocationDirectory;
import org.shg.shared.error.ApiException;
import org.shg.shared.idempotency.IdempotencyStore;
import org.shg.submissions.contract.SubmissionApprovalDirectory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class PaymentApprovalService {
    private final DataAccessGuard access;
    private final AdministrationGuard admin;
    private final SubmissionApprovalDirectory submissions;
    private final AllocationApprovalDirectory allocations;
    private final LoanAllocationDirectory loans;
    private final PaymentProofDirectory proof;
    private final PaymentApprovalRepository approvals;
    private final PaymentPostingDirectory posting;
    private final AuditWriter audit;
    private final IdempotencyStore idempotency;
    public PaymentApprovalService(DataAccessGuard access,AdministrationGuard admin,SubmissionApprovalDirectory submissions,AllocationApprovalDirectory allocations,
            LoanAllocationDirectory loans,PaymentProofDirectory proof,PaymentApprovalRepository approvals,PaymentPostingDirectory posting,AuditWriter audit,IdempotencyStore idempotency) {
        this.access=access;this.admin=admin;this.submissions=submissions;this.allocations=allocations;this.loans=loans;this.proof=proof;this.approvals=approvals;this.posting=posting;this.audit=audit;this.idempotency=idempotency;
    }
    public Changed decide(UUID submission,String key,Decide body) {
        var context=access.current(true);admin.require("REPAYMENT_APPROVE",false);submissions.authorize(context,submission,body.verdict()==Verdict.REJECTED);
        allocations.independent(context,submission);String operation="FINAL_PAYMENT_DECISION:"+submission;
        var replay=idempotency.replay(context.actor().userId(),operation,key,body,Changed.class);if(replay.isPresent()) { return replay.get(); }
        boolean positive=body.verdict()==Verdict.APPROVED;var source=submissions.lock(context,submission,body.expectedDraftVersion(),positive);
        var plan=allocations.latest(context,submission,body.planId(),body.expectedPlanRevision(),positive);
        if(positive) {
            var loan=loans.require(context,source.loanId());
            if(!loan.approvalId().equals(plan.plan().loanApprovalId()) || !plan.plan().verificationId().equals(source.verificationId())
                    || !body.bankAllocationConfirmed() || (plan.lines().stream().anyMatch(line->line.advance()) && !body.advanceApproved())) {
                throw new ApiException(409,"BANK_ALLOCATION_CONFIRMATION_REQUIRED","Confirm exact bank allocation and any advance instruction before approval.");
            }
            proof.recheck(context,source.draftId(),source.revisionId(),source.proof());posting.requireAvailable(context,source.loanId(),plan);
        }
        UUID approval=approvals.insert(context,source,body),batch=positive?posting.post(context,approval,plan):null;
        var result=new Changed(approval,submission,submissions.decided(context,source,body.verdict().name()),body.verdict().name(),batch);
        audit.appendChange(context.actor().userId(),"PAYMENT_FINAL_"+body.verdict().name(),"REPAYMENT_SUBMISSION",submission,body.reason(),
                Map.of("approvalId",approval,"loanId",source.loanId(),"posted",positive));
        idempotency.complete(context.actor().userId(),operation,key,body,result);return result;
    }
    public Decision get(UUID submission) { var context=access.current(false);submissions.requireRead(context,submission);return approvals.get(context,submission); }
}
