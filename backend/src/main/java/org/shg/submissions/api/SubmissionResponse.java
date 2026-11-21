package org.shg.submissions.api;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.shg.attachments.contract.PaymentProofDirectory.Pin;
import org.shg.repayments.api.RepaymentDraftResponse.Revision;

public record SubmissionResponse(UUID id,UUID draftId,UUID loanId,UUID revisionId,UUID submittedBy,Instant submittedAt,
        String status,long currentDraftVersion,boolean currentRequest,Revision revision,List<Pin> proof,Decision decision) {
    public record Decision(UUID id,String verdict,UUID reviewedBy,Instant reviewedAt,String reason) { }
    public record Changed(UUID submissionId,UUID draftId,long draftVersion,String status,UUID decisionId) { }
}
