package org.shg.submissions.contract;

import java.util.*;
import org.shg.allocations.contract.AllocationApprovalDirectory;
import org.shg.authorization.service.AdministrationGuard;
import org.shg.authorization.service.DataAccessGuard.Context;
import org.shg.submissions.repository.SubmissionRepository;
import org.shg.shared.error.ApiException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Current workflow observations only. A notice does not authorize or perform a decision. */
@Service @Transactional(propagation=Propagation.MANDATORY)
public class PaymentReminderDirectory {
    public record Candidate(UUID submissionId,String kind) { }
    private final NamedParameterJdbcTemplate jdbc;
    private final SubmissionRepository submissions;
    private final SubmissionReviewDirectory verification;
    private final SubmissionApprovalDirectory approval;
    private final AllocationApprovalDirectory allocations;
    private final AdministrationGuard administration;
    public PaymentReminderDirectory(NamedParameterJdbcTemplate jdbc,SubmissionRepository submissions,SubmissionReviewDirectory verification,
            SubmissionApprovalDirectory approval,AllocationApprovalDirectory allocations,AdministrationGuard administration) {
        this.jdbc=jdbc;this.submissions=submissions;this.verification=verification;this.approval=approval;this.allocations=allocations;this.administration=administration;
    }
    public List<Candidate> candidates(Context recipient,UUID loan) {
        var ids=jdbc.queryForList("""
                SELECT s.id FROM repayment_submissions s JOIN repayment_drafts d ON d.latest_submission_id=s.id
                LEFT JOIN payment_verifications v ON v.submission_id=s.id LEFT JOIN payment_approvals a ON a.submission_id=s.id
                WHERE s.loan_id=:loan AND coalesce(a.verdict,v.verdict,'SUBMITTED') IN ('SUBMITTED','VERIFIED','RETURNED_FOR_CORRECTION')
                ORDER BY s.submitted_at,s.id LIMIT 1001
                """,recipient.parameters().addValue("loan",loan),UUID.class);
        if(ids.size()>1000) { throw new ApiException(409,"REMINDER_BATCH_TOO_LARGE","This loan requires a batched review reminder worker."); }
        var result=new ArrayList<Candidate>();
        for(UUID id:ids) {
            var source=submissions.get(recipient,id);
            switch(source.status()) {
                case "SUBMITTED" -> {
                    if(verification.reminderEligible(recipient,id)) { result.add(new Candidate(id,"AWAITING_VERIFY")); }
                }
                case "VERIFIED" -> {
                    if(administration.organizationPermissions(recipient.actor().userId()).contains("REPAYMENT_APPROVE")
                            && approval.reminderEligible(recipient,id) && allocations.isIndependent(recipient,id)) {
                        result.add(new Candidate(id,"AWAITING_APPROVAL"));
                    }
                }
                case "RETURNED_FOR_CORRECTION" -> {
                    if(source.submittedBy().equals(recipient.actor().userId()) && submissions.hasPermission(recipient,id,"REPAYMENT_RECORD")) {
                        result.add(new Candidate(id,"PAYMENT_CORRECTION"));
                    }
                }
                default -> { }
            }
        }
        return List.copyOf(result);
    }
}
