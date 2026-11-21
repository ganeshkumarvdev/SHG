package org.shg.verification.service;

import java.util.Map;
import java.util.UUID;
import org.shg.attachments.contract.PaymentProofDirectory;
import org.shg.audit.service.AuditWriter;
import org.shg.authorization.service.DataAccessGuard;
import org.shg.shared.idempotency.IdempotencyStore;
import org.shg.submissions.api.SubmissionResponse.Changed;
import org.shg.submissions.contract.SubmissionReviewDirectory;
import org.shg.verification.api.PaymentVerificationController.Review;
import org.shg.verification.repository.VerificationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service @Transactional
public class PaymentVerificationService {
    private final DataAccessGuard access;
    private final SubmissionReviewDirectory submissions;
    private final PaymentProofDirectory proof;
    private final VerificationRepository decisions;
    private final IdempotencyStore retries;
    private final AuditWriter audit;
    public PaymentVerificationService(DataAccessGuard access,SubmissionReviewDirectory submissions,PaymentProofDirectory proof,
                                      VerificationRepository decisions,IdempotencyStore retries,AuditWriter audit) {
        this.access=access; this.submissions=submissions; this.proof=proof; this.decisions=decisions; this.retries=retries; this.audit=audit;
    }
    public Changed review(UUID id,String key,Review body) {
        var context=access.current(true); var target=submissions.authorize(context,id,body.verdict().name().equals("REJECTED"));
        String operation="VERIFY_PAYMENT:"+id;
        var replay=retries.replay(context.actor().userId(),operation,key,body,Changed.class); if(replay.isPresent()) { return replay.get(); }
        boolean verifying=body.verdict().name().equals("VERIFIED");
        var pins=submissions.lock(context,target,body.expectedVersion(),verifying);
        if(verifying) { proof.recheck(context,target.draftId(),target.revisionId(),pins); }
        UUID decision=UUID.randomUUID(); String verdict=body.verdict().name();
        decisions.insert(context,decision,id,verdict,body.reason());
        var result=new Changed(id,target.draftId(),submissions.reviewed(context,target,verdict),verdict,decision);
        audit.appendChange(context.actor().userId(),"PAYMENT_"+verdict,"REPAYMENT_SUBMISSION",id,body.reason(),
                Map.of("draftId",target.draftId(),"revisionId",target.revisionId(),"decisionId",decision,"before","SUBMITTED","after",verdict,"proof",pins));
        retries.complete(context.actor().userId(),operation,key,body,result); return result;
    }
}
