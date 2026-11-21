package org.shg.repayments.api;

import java.time.Instant;
import java.util.UUID;
import org.shg.repayments.domain.RepaymentFacts;

public record RepaymentDraftResponse(UUID id, UUID loanId, String status, long version, UUID createdBy,
        Instant createdAt, Revision currentRevision, Cancellation cancellation) {
    public record Revision(UUID id, int revision, String currency, RepaymentFacts facts, UUID capturedTermsVersionId,
            UUID capturedScheduleVersionId, boolean captureContextChanged, String reason, UUID createdBy, Instant createdAt) { }
    public record Cancellation(UUID id, String reason, UUID createdBy, Instant createdAt) { }
    public record Changed(UUID draftId, UUID revisionId, int revision, long version, String status) { }
}
